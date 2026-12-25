"""Asks the app for jobs, one after another, and holds on while the app restarts."""

import logging
import threading
from collections.abc import Callable, Iterator
from contextlib import contextmanager
from typing import TypeVar

from .app import AppUnavailable, JobGone

log = logging.getLogger(__name__)

_Job = TypeVar("_Job")
_Answer = TypeVar("_Answer")

_TRIES = 5


class Stopping(Exception):
    """The downloader is being stopped: the app gives the job out again in ten minutes."""


def one_after_another(
    what: str,
    take: Callable[[], _Job | None],
    finish: Callable[[_Job], None],
    stop: threading.Event,
    idle: float,
    about: str = "",
) -> None:
    """Until `stop` is set. `finish` never throws; `what`, and `about`, tell the jobs in the log."""
    said: str | None = ""  # Why the app gave no answer the last time, if it didn't.
    while not stop.is_set():
        job = None
        try:
            job = take()
            if said is not None:
                now = "The app answers again" if said else "The app answers, and takes the key"
                log.info("%s%s", about, now)
                said = None
        except AppUnavailable as e:
            if str(e) != said:  # Once, not every few seconds of a night.
                said = str(e)
                log.warning("No %s taken: %s", what, said)
        if job is None:
            stop.wait(idle)
        else:
            finish(job)


@contextmanager
def left_unfinished(job: str) -> Iterator[None]:
    """Ends a `job` that is no more, or not now, this downloader's to finish, and tells the log."""
    try:
        yield
    except JobGone:
        log.info("%s: nobody wants it any more", job)
    except Stopping:
        log.info("%s: left for later, the downloader stops", job)
    except AppUnavailable as e:
        log.warning("%s: lost, %s", job, e)


def persist(
    call: Callable[[], _Answer], check: Callable[[], None], stop: threading.Event, pause: float
) -> _Answer:
    """What is worth a few tries: the app may be restarting just now. `check` may throw to end it."""
    for left in reversed(range(_TRIES)):
        check()
        try:
            return call()
        except AppUnavailable:
            if left == 0:
                raise
            stop.wait(pause)
    raise AssertionError("unreachable")
