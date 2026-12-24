"""Takes jobs one after another and ends each: a video uploaded, or why there is none."""

import json
import logging
import os
import re
import shutil
import threading
import time
from pathlib import Path
from typing import Any

from . import formats, processes, versions
from .app import App, AppUnavailable, Job, JobGone, Result
from .guarded import READABLE
from .settings import Settings

log = logging.getLogger(__name__)

# Seconds: for finding out what an address is, and for a whole job (the app gives up at 3 hours).
PROBE_SECONDS = 5 * 60
JOB_SECONDS = 2 * 60 * 60

UPLOAD_TRIES = 5

# Instagram lists a post's pictures too, up to 20 with the videos. More is no post but a channel.
POST_ITEMS = 20

# What yt-dlp is told every time. Its own defaults for the rest: no login, no cookies of anybody, no
# other browser or player than it asks as by itself. Of its sites only those it knows by name.
COMMON = (
    "--ignore-config",
    "--no-plugin-dirs",
    "--no-cache-dir",
    "--ies=default,-generic",
    "--proxy=",
    "--no-playlist",
    "--socket-timeout=30",
    "--color=never",
    "--no-progress",
    "--no-mtime",
)

# yt-dlp has no code for "there is no video here"; each site says it in words of its own. A site that
# has one and doesn't give it is a refusal, also when it says "No video found. … logged-in".
_NO_VIDEO = re.compile(
    r"no suitable extractor|unsupported url|there is no video|is not a video|isn.t a video"
    r"|does(?: not|n.t) contain (?:a |any )?video|no videos? (?:in|on) th"
    r"|no videos?(?: content|/audio)?(?: could be| was| were)? found"
    # Telegram's: the post was read, and holds none.
    r"|\bextractor \S+ returned nothing",
    re.IGNORECASE,
)
# So it is when yt-dlp read less than all of it.
_REFUSED = re.compile(
    r"log(?:ged)?[ -]?in|sign in|cookies|geo|restricted|private|rate.?limit|unable to extract",
    re.IGNORECASE,
)


class _Ended(Exception):
    def __init__(self, result: Result, why: str = ""):
        super().__init__(why)
        self.result = result


def _without_video(said: list[str]) -> _Ended:
    """Why there is no video, by what yt-dlp says; a refusal goes before all else."""
    if not any(map(_REFUSED.search, said)):
        if any(map(_NO_VIDEO.search, said)):
            return _Ended(Result.NOT_VIDEO)
        if any(map(processes.no_connection, said)):
            return _Ended(Result.NO_CONNECTION, processes.reason(said))
    return _Ended(Result.FAILED, processes.reason(said))


def _withheld(video: dict[str, Any]) -> bool:
    """Whether the site names a video, which has a length, but gives none of it."""
    return not video.get("formats") and bool(video.get("duration"))


def _only_video(entries: list[Any]) -> dict[str, Any]:
    """The one video of a post, among pictures or alone; a channel, or several, is none."""
    if not all(isinstance(e, dict) for e in entries):
        raise _Ended(Result.FAILED, "(an answer that can't be read)")
    # Those of a channel are only addresses, also with a length.
    given = [e for e in entries if e.get("_type", "video") == "video"]
    if any(map(_withheld, given)):
        raise _Ended(Result.FAILED, "(a video not given)")
    videos = [e for e in given if e.get("formats")]
    if len(videos) != 1 or len(given) != len(entries) or len(entries) > POST_ITEMS:
        raise _Ended(Result.NOT_VIDEO, "(a list)")
    return videos[0]


class _Stopping(Exception):
    """The downloader is being stopped: the app gives the job out again in ten minutes."""


class Downloader:
    def __init__(self, settings: Settings, app: App, stop: threading.Event):
        self._settings = settings
        self._app = app
        self._stop = stop
        self._work = settings.data / "work"

    def run(self) -> None:
        """Until `stop` is set. Whatever goes wrong with one job, the next is taken."""
        self._clear()  # What a crash left.
        log.info("Started with yt-dlp %s", versions.in_use(self._settings.data))
        said: str | None = ""  # Why the app gave no answer the last time, if it didn't.
        while not self._stop.is_set():
            job = None
            try:
                job = self._app.take()
                if said is not None:
                    log.info("The app answers again" if said else "The app answers, and takes the key")
                    said = None
            except AppUnavailable as e:
                if str(e) != said:  # Once, not every few seconds of a night.
                    said = str(e)
                    log.warning("No job taken: %s", said)
            if job is None:
                self._stop.wait(self._settings.idle)
            else:
                self.finish(job)
        log.info("Stopped")

    def finish(self, job: Job) -> None:
        """Does the job; never throws, and leaves no file."""
        log.info("Job %s taken", job.id)
        try:
            self._clear()
            _Running(self._settings, self._app, self._stop, self._work, job).finish()
        except JobGone:
            log.info("Job %s: nobody wants it any more", job.id)
        except _Stopping:
            log.info("Job %s: left for later, the downloader stops", job.id)
        except AppUnavailable as e:
            log.warning("Job %s: lost, %s", job.id, e)
        except Exception as e:  # The type only: its text may hold the address.
            log.error("Job %s: broken by %s", job.id, type(e).__name__)
            try:
                self._app.result(job, Result.FAILED)
            except (AppUnavailable, JobGone):
                pass
        finally:
            shutil.rmtree(self._work, ignore_errors=True)

    def _clear(self) -> None:
        shutil.rmtree(self._work, ignore_errors=True)
        self._work.mkdir(parents=True, mode=0o700)


class _Running:
    """One job, with a second thread that tells the app every minute that it goes on."""

    def __init__(
        self, settings: Settings, app: App, stop: threading.Event, work: Path, job: Job
    ):
        self._settings = settings
        self._app = app
        self._stop = stop
        self._work = work
        self._job = job
        self._deadline = time.monotonic() + JOB_SECONDS
        self._video = False
        self._gone = threading.Event()
        self._over = threading.Event()

    def finish(self) -> None:
        beating = threading.Thread(target=self._beat, daemon=True)
        beating.start()
        try:
            try:
                file = self._download()
            except _Ended as e:
                log.info("Job %s: %s %s", self._job.id, e.result.value, e)
                self._persist(lambda: self._app.result(self._job, e.result))
                return
            size = file.stat().st_size
            if self._persist(lambda: self._app.upload(self._job, file)):
                log.info("Job %s: kept, %d MB", self._job.id, size // 1_000_000)
            else:
                log.warning("Job %s: the app refused the file", self._job.id)
        finally:
            self._over.set()
            beating.join(5)

    def _beat(self) -> None:
        while not self._over.wait(self._settings.beat):
            try:
                self._app.going(self._job, self._video)
            except JobGone:
                self._gone.set()
                return
            except AppUnavailable:
                pass  # The app restarts; the next word is in time.

    def _check(self) -> None:
        if self._stop.is_set():
            raise _Stopping
        if self._gone.is_set():
            raise JobGone

    def _persist(self, call):
        """The end of a job is worth a few tries: the app may be restarting just now."""
        for left in reversed(range(UPLOAD_TRIES)):
            self._check()
            try:
                return call()
            except AppUnavailable:
                if left == 0:
                    raise
                self._stop.wait(self._settings.upload_pause)
        raise AssertionError("unreachable")

    def _download(self) -> Path:
        info = self._probe()
        seconds = info.get("duration")
        if not isinstance(seconds, int | float):
            seconds = None
        chosen = formats.choose(info, self._job.max_bytes)
        if chosen is Result.NOT_VIDEO:
            raise _Ended(chosen)
        self._not_long(seconds)
        if isinstance(chosen, Result):
            raise _Ended(chosen, "(nothing suitable is offered)" if chosen is Result.FAILED else "")
        self._video = True
        try:
            self._app.going(self._job, True)
        except AppUnavailable:
            pass  # The next beat says it.
        file = self._fetch(info, chosen)
        self._look_at(file)
        return file

    def _not_long(self, seconds: float | None) -> None:
        limit = self._job.max_seconds
        if limit is not None and seconds is not None and seconds > limit:
            raise _Ended(Result.LONG)

    def _probe(self) -> dict[str, Any]:
        """What yt-dlp knows of the video, before any of it is downloaded; it has `formats`."""
        said = self._ytdlp(
            [
                "--dump-single-json",
                "--ignore-no-formats-error",
                "--flat-playlist",
                f"--playlist-items=1:{POST_ITEMS + 1}",
                "--",
                self._job.address,
            ],
            PROBE_SECONDS,
            lambda: None,
            too_slow=Result.NO_CONNECTION,  # One timeout after another.
        )
        try:
            info = json.loads(said.output)
        except ValueError:
            info = False
        if info is None:  # A few sites' way to say that there is no video.
            info = {}
        if not isinstance(info, dict):
            raise _Ended(Result.FAILED, "(an answer that can't be read)")
        if info.get("_type", "video") != "video":
            entries = info.get("entries") or []
            if not isinstance(entries, list):
                raise _Ended(Result.FAILED, "(an answer that can't be read)")
            info = _only_video([e for e in entries if e])
        if info.get("is_live") or info.get("live_status") in ("is_live", "is_upcoming", "post_live"):
            raise _Ended(Result.FAILED, "(live)")
        if not isinstance(info.get("formats"), list) or not info["formats"]:
            if _withheld(info):
                raise _Ended(Result.FAILED, "(a video not given)")
            # With `--ignore-no-formats-error` why there is none is only a warning.
            ended = _without_video(processes.warnings(said.errors))
            unread = info.get("extractor_key") == "Twitter" and info.get("timestamp") is None
            if ended.result is Result.NOT_VIDEO and unread:
                # An answer without a post, of which yt-dlp says that the post has no video.
                raise _Ended(Result.FAILED, "(not shown)")
            raise ended
        return info

    def _fetch(self, info: dict[str, Any], chosen: list[formats.Format]) -> Path:
        """Downloads what was chosen: yt-dlp gets nothing else to choose from, nor any title."""
        asked = self._work / "info.json"
        asked.write_text(
            json.dumps(
                {
                    "_type": "video",
                    "id": "video",
                    "title": "video",
                    "extractor": info.get("extractor"),
                    "extractor_key": info.get("extractor_key"),
                    "duration": info.get("duration"),
                    "formats": chosen,
                }
            )
        )
        file = self._work / "video.mp4"

        def not_too_large() -> None:
            # The parts as they arrive, whatever the site said of their size; not the joined copy.
            joined = {file.name} if len(chosen) > 1 else set()
            size = 0
            for part in self._work.iterdir():
                if part.name.startswith("video.") and ".temp." not in part.name:
                    if part.name not in joined:
                        try:
                            size += part.stat().st_size
                        except FileNotFoundError:
                            pass  # Renamed or joined just now.
            if size > self._job.max_bytes:
                raise _Ended(Result.TOO_LARGE)

        self._ytdlp(
            [
                "--format=bv*+ba/b/bv*",
                "--merge-output-format=mp4",
                "--remux-video=mp4",
                "--output=video.%(ext)s",
                f"--load-info-json={asked}",
            ],
            max(1, self._deadline - time.monotonic()),
            not_too_large,
        )
        if not file.is_file():
            raise _Ended(Result.FAILED, "(no file)")
        if file.stat().st_size > self._job.max_bytes:
            raise _Ended(Result.TOO_LARGE)
        return file

    def _look_at(self, file: Path) -> None:
        """The file holds what the source said, or didn't say: H.264, AAC, 720p, not too long."""
        try:
            said = processes.run(
                ["ffprobe", "-v", "error", *READABLE, "-print_format", "json"]
                + ["-show_entries", "format=duration:stream=codec_type,codec_name,width,height"]
                + [f"file:{file}"],
                self._work,
                self._environment(),
                60,
                self._check,
            )
        except (processes.Failed, processes.TooSlow):
            raise _Ended(Result.FAILED, "(a broken file)") from None
        found = json.loads(said.output)
        videos = [s for s in found["streams"] if s.get("codec_type") == "video"]
        sounds = [s for s in found["streams"] if s.get("codec_type") == "audio"]
        if not videos or any(
            v.get("codec_name") != "h264" or min(v["width"], v["height"]) > formats.MAX_SIDE
            for v in videos
        ):
            raise _Ended(Result.FAILED, "(not H.264 up to 720p)")
        if any(s.get("codec_name") != "aac" for s in sounds):
            raise _Ended(Result.FAILED, "(not AAC)")
        self._not_long(float(found["format"].get("duration") or 0))

    def _ytdlp(
        self, arguments: list[str], seconds: float, check, too_slow: Result = Result.FAILED
    ) -> processes.Said:
        def both() -> None:
            self._check()
            check()

        try:
            return processes.run(
                [*self._settings.ytdlp, *COMMON, *arguments],
                self._work,
                self._environment(),
                seconds,
                both,
            )
        except processes.TooSlow:
            raise _Ended(too_slow, "(too slow)") from None
        except processes.Failed as e:
            raise _without_video(processes.errors(e.said)) from None

    def _environment(self) -> dict[str, str]:
        """Nothing of this process's own, whose environment has the key."""
        paths = [str(Path(__file__).parent.parent)]
        newer = versions.newest(self._settings.data)
        if newer is not None:
            paths.insert(0, str(newer))
        return {
            "PATH": os.environ.get("PATH", "/usr/local/bin:/usr/bin:/bin"),
            "PYTHONPATH": os.pathsep.join(paths),
            "HOME": str(self._work),
            "TMPDIR": str(self._work),
            "LANG": "C.UTF-8",
        }
