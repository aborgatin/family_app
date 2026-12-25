"""Runs yt-dlp, ffprobe and `fetching`, and stops them when the job is over, too large or too slow."""

import os
import re
import shutil
import signal
import subprocess
import time
from collections.abc import Callable, Mapping, Sequence
from pathlib import Path
from typing import NamedTuple

# The end of what a program says of its failure.
_KEPT_BYTES = 8 * 1024


class Failed(Exception):
    """The program ended with an error; `said` is what it wrote, a stranger's text."""

    def __init__(self, said: str):
        super().__init__("failed")
        self.said = said


class TooSlow(Exception):
    pass


class Said(NamedTuple):
    """What a program wrote; `errors` the end of it, a stranger's text."""

    output: bytes
    errors: str


def run(
    command: Sequence[str],
    folder: Path,
    environment: Mapping[str, str],
    seconds: float,
    check: Callable[[], None],
) -> Said:
    """What the program wrote. `check` runs twice a second and may throw to stop it.

    Whatever ends this, nothing the program started runs on: they are a process group of their own.
    """
    output, errors = folder / "output", folder / "errors"
    deadline = time.monotonic() + seconds
    with output.open("wb") as out, errors.open("wb") as err:
        process = subprocess.Popen(
            command,
            stdin=subprocess.DEVNULL,
            stdout=out,
            stderr=err,
            cwd=folder,
            env=dict(environment),
            start_new_session=True,
        )
        try:
            while process.poll() is None:
                check()
                if time.monotonic() > deadline:
                    raise TooSlow
                try:
                    process.wait(0.5)
                except subprocess.TimeoutExpired:
                    pass
        finally:
            try:
                os.killpg(process.pid, signal.SIGKILL)
            except (ProcessLookupError, PermissionError):
                pass
            process.wait()
    with errors.open("rb") as err:
        err.seek(max(0, errors.stat().st_size - _KEPT_BYTES))
        said = err.read().decode(errors="replace")
    if process.returncode != 0:
        raise Failed(said)
    return Said(output.read_bytes(), said)


def fresh(folder: Path) -> None:
    """The folder a program is to run in, empty and for this user only."""
    shutil.rmtree(folder, ignore_errors=True)
    folder.mkdir(parents=True, mode=0o700)


def environment(folder: Path, *modules: Path) -> dict[str, str]:
    """For a program run in the folder: nothing of this process's own, which has the key.

    `modules`: where it looks for Python's modules before this program's own.
    """
    paths = [*modules, Path(__file__).parent.parent]
    return {
        "PATH": os.environ.get("PATH", "/usr/local/bin:/usr/bin:/bin"),
        "PYTHONPATH": os.pathsep.join(map(str, paths)),
        "HOME": str(folder),
        "TMPDIR": str(folder),
        "LANG": "C.UTF-8",
    }


# The site gave no answer, or not all of it. In the words of Python on Linux and macOS.
_NO_CONNECTION = (
    r"timed? ?out|connection (?:refused|reset|aborted|broken)|closed connection|more expected"
    r"|bytes, expected|no route to host|host is (?:down|unreachable)|network is (?:down|unreachable)"
    r"|name resolution|name or service not known|nodename nor servname|unexpected.eof"
)

# What sites and yt-dlp say of a failure, and what the log says of it. The first that fits.
_UNKNOWN = "for a reason not known here"
_REASONS = (
    (r"not a public address|no other program fetches", "it leads somewhere not public"),
    (r"log(?:ged)?[ -]?in|sign in|cookies|not a bot", "it asks for a login"),
    (r"\bprivate\b", "it is private"),
    (r"\bgeo|(?:in|from) your (?:country|location|region)", "not in this country"),
    (r"rate.?limit|too many requests|HTTP Error 429", "too many requests"),
    (r"HTTP Error (\d{3})\b", "it answered {}"),
    (_NO_CONNECTION, "no connection to it"),
    (r"too much memory", "it takes too much memory"),
    (r"\bDRM\b", "it is protected"),
    (r"unavailable|not available|not exist|not found|removed|deleted", "it isn't there"),
)


def errors(said: str) -> list[str]:
    """What yt-dlp gave up with, strangers' texts, without addresses and the video's own name."""
    return _lines(said, "ERROR")


def warnings(said: str) -> list[str]:
    """What yt-dlp didn't give up for, each as in `errors`."""
    return _lines(said, "WARNING")


def _lines(said: str, kind: str) -> list[str]:
    said = said.replace(f"{kind}: \r", f"{kind}: ")  # So it starts an error while downloading.
    lines = (re.sub(r"\S*://\S*", "", s) for s in said.splitlines() if s.startswith(kind))
    return [re.sub(rf"^{kind}:\s*(\[[\w:.-]{{1,40}}\])(?:\s+\S+:)?", r"\1", line) for line in lines]


def no_connection(error: str) -> bool:
    """Whether the site wasn't reached; one that answered, or is kept from us by the guard, was."""
    return bool(re.search(_NO_CONNECTION, error, re.IGNORECASE)) and not re.search(
        r"HTTP Error \d|not a public address", error, re.IGNORECASE
    )


def reason(said: list[str]) -> str:
    """For the log, the first of `errors` that is known here."""
    reasons = [_reason(error) for error in said] or [_UNKNOWN]
    return next((why for why in reasons if not why.endswith(_UNKNOWN)), reasons[0])


def _reason(error: str) -> str:
    """Which of yt-dlp's sites it was, and why in words of our own."""
    site = re.match(r"\[[\w:.-]+\] ", error)
    for pattern, why in _REASONS:
        found = re.search(pattern, error, re.IGNORECASE | re.ASCII)
        if found:
            break
    else:
        found, why = None, _UNKNOWN
    return (site[0] if site else "") + (why.format(*found.groups()) if found else why)
