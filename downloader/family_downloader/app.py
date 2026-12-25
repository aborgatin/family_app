"""The app's side of the contract: all the downloader's key can do."""

import http.client
import json
import urllib.error
import urllib.request
from dataclasses import dataclass
from enum import Enum
from pathlib import Path
from typing import Any, BinaryIO

TIMEOUT = 60

# As long as an address of the app's may be, and more.
_HEADER_LENGTH = 4000


class Result(Enum):
    """How a job ends without a video."""

    NOT_VIDEO = "NOT_VIDEO"
    LONG = "LONG"
    TOO_LARGE = "TOO_LARGE"
    FAILED = "FAILED"
    # The site wasn't reached, so nothing is known: the app gives the job out again after a while.
    NO_CONNECTION = "NO_CONNECTION"


@dataclass(frozen=True)
class Job:
    id: str
    address: str
    max_seconds: int | None
    max_bytes: int


@dataclass(frozen=True)
class PageStep:
    """What to ask a site next for a page job; without an address, only to answer."""

    id: str
    step: int
    address: str | None
    headers: dict[str, str]
    max_bytes: int


@dataclass(frozen=True)
class SiteAnswer:
    """What came of asking: a status, `REFUSED` or `NO_CONNECTION`; `body` only of a 200."""

    said: str
    address: str | None = None
    content_type: str | None = None
    body: bytes = b""


class AppUnavailable(Exception):
    """The app didn't answer, or not as it should: later again. Its text is fit for the log."""


class JobGone(Exception):
    """The job is no longer this downloader's: nothing it does counts."""


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """The key goes to the app and nowhere else."""

    def redirect_request(self, *_args, **_kwargs):
        return None


class App:
    def __init__(self, url: str, key: str):
        self._url = url + "/api/downloader"
        self._key = key
        # No proxy, whatever the environment says.
        self._http = urllib.request.build_opener(urllib.request.ProxyHandler({}), _NoRedirect)

    def take(self) -> Job | None:
        answer = self._call("/jobs", b"")
        if not answer:
            return None
        try:
            job = json.loads(answer)
            return Job(job["id"], job["address"], job["maxSeconds"], job["maxBytes"])
        except (ValueError, KeyError, TypeError) as e:
            raise AppUnavailable("the app's job can't be read") from e

    def going(self, job: Job, video: bool) -> None:
        self._call(f"/jobs/{job.id}/going", json.dumps({"video": video}).encode())

    def result(self, job: Job, result: Result) -> None:
        self._call(f"/jobs/{job.id}/result", json.dumps({"result": result.value}).encode())

    def upload(self, job: Job, file: Path) -> bool:
        """Whether the app took the video; `False`: it refused the file, and ended the job itself."""
        with file.open("rb") as body:
            try:
                self._call(f"/jobs/{job.id}/video", body, "video/mp4", file.stat().st_size)
                return True
            except _Refused as e:
                if e.status in (413, 415):
                    return False
                raise

    def take_page(self) -> PageStep | None:
        answer = self._call("/pages", b"")
        return _step(_read(answer)) if answer else None

    def answer_page(self, step: PageStep, answer: SiteAnswer) -> PageStep | str:
        """The next step, or how the job ended."""
        headers = {"Site-Answer": answer.said}
        for name, value in (
            ("Site-Address", answer.address),
            ("Site-Content-Type", answer.content_type),
        ):
            # A stranger's text: what is no plain header is left out.
            if value and len(value) <= _HEADER_LENGTH and value.isascii() and value.isprintable():
                headers[name] = value
        said = _read(
            self._call(
                f"/pages/{step.id}/{step.step}",
                answer.body,
                "application/octet-stream",
                headers=headers,
            )
        )
        try:
            return str(said["result"]) if said["next"] is None else _step(said["next"])
        except (KeyError, TypeError) as e:
            raise AppUnavailable("the app's answer can't be read") from e

    def _call(
        self,
        path: str,
        body: bytes | BinaryIO,
        content_type: str = "application/json",
        length: int | None = None,
        headers: dict[str, str] | None = None,
    ) -> bytes:
        request = urllib.request.Request(self._url + path, data=body, method="POST")
        request.add_header("Authorization", "Bearer " + self._key)
        request.add_header("Content-Type", content_type)
        for name, value in (headers or {}).items():
            request.add_header(name, value)
        if length is not None:
            request.add_header("Content-Length", str(length))
        try:
            with self._http.open(request, timeout=TIMEOUT) as answer:
                return answer.read()
        except urllib.error.HTTPError as e:
            with e:
                if e.code == 410:
                    raise JobGone from None
                raise _Refused(e.code) from None
        except (OSError, http.client.HTTPException) as e:
            cause = getattr(e, "reason", e)  # As a certificate or a name that is wrong.
            raise AppUnavailable(f"the app doesn't answer ({type(cause).__name__})") from None


def _read(answer: bytes) -> Any:
    try:
        return json.loads(answer)
    except ValueError as e:
        raise AppUnavailable("the app's answer can't be read") from e


def _step(said: Any) -> PageStep:
    try:
        headers = dict(said["headers"])
        return PageStep(said["id"], said["step"], said["address"], headers, said["maxBytes"])
    except (KeyError, TypeError, ValueError) as e:
        raise AppUnavailable("the app's job can't be read") from e


class _Refused(AppUnavailable):
    def __init__(self, status: int):
        super().__init__(
            "the app refuses the key: is it the one in the app's settings?"
            if status == 401
            else f"the app answered {status}"
        )
        self.status = status
