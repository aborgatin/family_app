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


def for_the_log(said: str) -> str:
    """A stranger's text on one short line, without control characters or addresses."""
    line = next((s for s in reversed(said.splitlines()) if s.startswith("ERROR")), "")
    line = re.sub(r"\S*://\S*", "(address)", line)
    line = re.sub(r"^ERROR:\s*(\[[\w:.-]{1,40}\])\s+\S+:", r"\1", line)
    return "".join(c if c.isprintable() else " " for c in line)[:200].strip() or "(nothing)"
