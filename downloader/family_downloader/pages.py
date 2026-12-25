"""Page jobs (#317): brings the app what is at the addresses it names, one after another.

The app reads what is brought and says what to ask next. They have a thread of their own beside the
videos', so neither kind waits for the other.
"""

import json
import logging
import shutil
import threading
from dataclasses import dataclass
from pathlib import Path

from . import processes
from .app import App, AppUnavailable, JobGone, PageStep, SiteAnswer
from .asking import one_after_another, persist
from .settings import Settings

log = logging.getLogger(__name__)

# For one address, redirects and all.
SECONDS = 60

# How the app says that a job ended, and what the log says of it.
_ENDS = {
    "KEPT": "kept",
    "NOTHING": "nothing to keep there",
    "FAILED": "not to be had",
    "LATER": "later again",
}


class _Stopping(Exception):
    """The downloader is being stopped: the app gives the job out again in ten minutes."""


@dataclass(frozen=True)
class _Brought:
    answer: SiteAnswer
    why: str = ""


class Pages:
    def __init__(self, settings: Settings, app: App, stop: threading.Event):
        self._settings = settings
        self._app = app
        self._stop = stop
        self._work = settings.data / "pages"

    def run(self) -> None:
        """Until `stop` is set. Whatever goes wrong with one job, the next is taken."""
        shutil.rmtree(self._work, ignore_errors=True)  # What a crash left.
        one_after_another(
            "page job",
            self._app.take_page,
            self.finish,
            self._stop,
            self._settings.idle,
            about="Page jobs: ",
        )

    def finish(self, first: PageStep) -> None:
        """Does the job; never throws, and leaves no file."""
        log.info("Page job %s taken", first.id)
        try:
            log.info("Page job %s: %s", first.id, self._ended(first))
        except JobGone:
            log.info("Page job %s: nobody wants it any more", first.id)
        except _Stopping:
            log.info("Page job %s: left for later, the downloader stops", first.id)
        except AppUnavailable as e:
            log.warning("Page job %s: lost, %s", first.id, e)
        except Exception as e:  # The type only: its text may hold the address.
            log.error("Page job %s: broken by %s", first.id, type(e).__name__)
        finally:
            shutil.rmtree(self._work, ignore_errors=True)

    def _ended(self, first: PageStep) -> str:
        """How the job ended, for the log, with the last thing that wasn't to be had."""
        step, why = first, ""
        while True:
            brought = self._bring(step)
            why = brought.why or why
            said = persist(
                lambda step=step, answer=brought.answer: self._app.answer_page(step, answer),
                self._check,
                self._stop,
                self._settings.upload_pause,
            )
            if isinstance(said, str):
                return _ENDS.get(said, "ended") + (f" ({why})" if why else "")
            step = said

    def _check(self) -> None:
        if self._stop.is_set():
            raise _Stopping

    def _bring(self, step: PageStep) -> _Brought:
        if step.address is None:  # The app has something to do itself: only to go on.
            return _Brought(SiteAnswer("NO_CONNECTION"))
        shutil.rmtree(self._work, ignore_errors=True)
        self._work.mkdir(parents=True, mode=0o700)
        ask = {"address": step.address, "headers": step.headers, "max_bytes": step.max_bytes}
        (self._work / "ask.json").write_text(json.dumps(ask))
        try:
            output = processes.run(
                self._settings.fetching,
                self._work,
                processes.environment(self._work),
                SECONDS,
                self._check,
            ).output
        except processes.TooSlow:
            return _Brought(SiteAnswer("NO_CONNECTION"), "no connection to it")
        except processes.Failed:  # Too much memory, say.
            return _Brought(SiteAnswer("REFUSED"), "it can't be read")
        said = json.loads(output)
        body = self._work / "body"
        return _Brought(
            SiteAnswer(
                said["answer"],
                said.get("address"),
                said.get("kind"),
                body.read_bytes() if said["answer"] == "200" else b"",
            ),
            said.get("why", ""),
        )
