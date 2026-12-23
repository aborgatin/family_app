"""Runs yt-dlp and ffprobe, and stops them when the job is over, too large or too slow."""

import os
import re
import signal
import subprocess
import time
from collections.abc import Callable, Mapping, Sequence
from pathlib import Path

# The end of what a program says of its failure.
_KEPT_BYTES = 8 * 1024


class Failed(Exception):
    """The program ended with an error; `said` is what it wrote, a stranger's text."""

    def __init__(self, said: str):
        super().__init__("failed")
        self.said = said


class TooSlow(Exception):
    pass


def run(
    command: Sequence[str],
    folder: Path,
    environment: Mapping[str, str],
    seconds: float,
    check: Callable[[], None],
) -> bytes:
    """What the program wrote to its output. `check` runs twice a second and may throw to stop it.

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
    if process.returncode != 0:
        with errors.open("rb") as err:
            err.seek(max(0, errors.stat().st_size - _KEPT_BYTES))
            raise Failed(err.read().decode(errors="replace"))
    return output.read_bytes()


# What sites and yt-dlp say of a failure, and what the log says of it. The first that fits.
_REASONS = (
    (r"not a public address|no other program fetches", "it leads somewhere not public"),
    (r"log(?:ged)?[ -]?in|sign in|cookies|not a bot", "it asks for a login"),
    (r"\bprivate\b", "it is private"),
    (r"\bgeo|(?:in|from) your (?:country|location|region)", "not in this country"),
    (r"rate.?limit|too many requests|HTTP Error 429", "too many requests"),
    (r"HTTP Error (\d{3})\b", "it answered {}"),
    (r"timed? ?out|connection|resolve|network", "no connection to it"),
    (r"too much memory", "it takes too much memory"),
    (r"\bDRM\b", "it is protected"),
    (r"unavailable|not available|not exist|not found|removed|deleted", "it isn't there"),
)


def last_error(said: str) -> str:
    """What yt-dlp gave up with, a stranger's text, without addresses and the video's own name."""
    line = next((s for s in reversed(said.splitlines()) if s.startswith("ERROR")), "")
    line = re.sub(r"\S*://\S*", "", line)
    return re.sub(r"^ERROR:\s*(\[[\w:.-]{1,40}\])\s+\S+:", r"\1", line)


def reason(error: str) -> str:
    """The `last_error` for the log: which of yt-dlp's sites it was, and why in words of our own."""
    site = re.match(r"\[[\w:.-]+\] ", error)
    for pattern, why in _REASONS:
        found = re.search(pattern, error, re.IGNORECASE | re.ASCII)
        if found:
            break
    else:
        found, why = None, "for a reason not known here"
    return (site[0] if site else "") + (why.format(*found.groups()) if found else why)
