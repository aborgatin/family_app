"""A site with videos and an app with jobs, both on this computer. No test calls anything else."""

import json
import subprocess
import tempfile
import threading
import time
from collections.abc import Callable
from dataclasses import dataclass
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

KEY = "a-key-only-for-tests-of-the-downloader"


def ffmpeg(*arguments: str) -> None:
    subprocess.run(["ffmpeg", "-v", "error", "-y", *arguments], check=True)


class Media:
    """Tiny real files, made once by the ffmpeg of the image."""

    _made: Path | None = None

    @classmethod
    def folder(cls) -> Path:
        if cls._made is None:
            folder = Path(tempfile.mkdtemp())
            picture = ["-f", "lavfi", "-i", "testsrc=size=320x180:rate=10:duration=2"]
            tone = ["-f", "lavfi", "-i", "sine=duration=2"]
            h264 = ["-c:v", "libx264", "-pix_fmt", "yuv420p"]
            ffmpeg(*picture, *h264, str(folder / "video.mp4"))
            ffmpeg(*tone, "-c:a", "aac", str(folder / "sound.m4a"))
            ffmpeg(*picture, *tone, *h264, "-c:a", "aac", str(folder / "both.mp4"))
            hevc = ["-c:v", "libx265", "-x265-params", "log-level=error", "-tag:v", "hvc1"]
            ffmpeg(*picture, *hevc, str(folder / "hevc.mp4"))
            large = ["-vf", "scale=1920:1080", *h264]
            ffmpeg(*picture, *large, str(folder / "1080.mp4"))
            hls = ["-c", "copy", "-hls_time", "1", "-hls_playlist_type", "vod"]
            ffmpeg("-i", str(folder / "both.mp4"), *hls, str(folder / "list.m3u8"))
            # Files of this computer's own that a "video" from a site names, for ffmpeg to put in.
            trap = f"#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXTINF:2,\nfile://{folder}/both.mp4\n#EXT-X-ENDLIST\n"
            (folder / "trap.mp4").write_text(trap)
            (folder / "dash.mp4").write_text(
                '<?xml version="1.0"?><MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" '
                'mediaPresentationDuration="PT2S" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011">'
                '<Period><AdaptationSet mimeType="video/mp4"><Representation id="1" bandwidth="1">'
                f"<BaseURL>file://{folder}/both.mp4</BaseURL></Representation></AdaptationSet></Period></MPD>"
            )
            (folder / "concat.mp4").write_text("ffconcat version 1.0\nfile both.mp4\n")
            cls._made = folder
        return cls._made


class _Server:
    def __init__(self, answer: Callable[[BaseHTTPRequestHandler], None]):
        class Handler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def do_GET(self):
                answer(self)

            do_POST = do_GET

            def log_message(self, *_):
                pass

        self._http = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self._http.daemon_threads = True
        self.port = self._http.server_address[1]
        self.url = f"http://127.0.0.1:{self.port}"
        threading.Thread(target=self._http.serve_forever, args=(0.05,), daemon=True).start()

    def close(self) -> None:
        self._http.shutdown()
        self._http.server_close()


def answer(request: BaseHTTPRequestHandler, status: int, body: bytes = b"", **headers) -> None:
    request.send_response(status)
    for name, value in headers.items():
        request.send_header(name.replace("_", "-"), value)
    if status != 204:
        request.send_header("Content-Length", str(len(body)))
    request.end_headers()
    request.wfile.write(body)


@dataclass(frozen=True)
class Redirect:
    to: str


class Site(_Server):
    """`pages[name]` is what the site says `/watch/<name>` is; its files are `/media/<file>`.

    `real` holds what yt-dlp's own sites answer, by the beginning of `<host>/<path>`: a page's text,
    JSON, a file, a status, or where it redirects to. What isn't there is a 404.
    """

    def __init__(self):
        self.real: dict[str, str | dict | Path | int | Redirect] = {}
        self.pages: dict[str, dict] = {}
        self.asked: list[str] = []
        self.told: list[dict[str, str]] = []  # The headers of each request.
        self.content_type: str | None = None  # The type it says of what `real` holds.
        super().__init__(self._answer)

    def watch(self, name: str) -> str:
        return f"{self.url}/watch/{name}"

    def video(self, name: str, *formats: dict, **more) -> str:
        self.pages[name] = {"id": name, "title": "../../Имя", "duration": 2, "formats": formats} | more
        return self.watch(name)

    def format(self, file: str, **more) -> dict:
        return {"format_id": file, "url": f"{self.url}/media/{file}", "ext": file[-3:]} | more

    def split(self, **more) -> list[dict]:
        """The video and the sound apart, as YouTube has them."""
        video = {"vcodec": "avc1.4d401f", "acodec": "none", "width": 320, "height": 180}
        sound = {"vcodec": "none", "acodec": "mp4a.40.2"}
        return [
            self.format("video.mp4", **video, **more),
            self.format("sound.m4a", **sound, **more),
        ]

    def _answer(self, request) -> None:
        self.asked.append(request.path)
        self.told.append(dict(request.headers))
        request.rfile.read(int(request.headers.get("Content-Length") or 0))
        _, kind, name = request.path.split("/", 2)
        if kind == "api":
            page = self.pages.get(name)
            answer(request, 200 if page else 404, json.dumps(page).encode())
        elif kind == "real":
            said = next((said for start, said in self.real.items() if name.startswith(start)), 404)
            if isinstance(said, int):
                answer(request, said)
            elif isinstance(said, Redirect):
                answer(request, 302, Location=said.to)
            elif isinstance(said, Path):
                answer(request, 200, said.read_bytes())
            else:
                text = said if isinstance(said, str) else json.dumps(said)
                more = {"Content_Type": self.content_type} if self.content_type else {}
                answer(request, 200, text.encode(), **more)
        elif kind == "silent":  # Takes the question and never answers.
            time.sleep(10)
        elif kind in ("cut", "half"):  # The connection ends before the answer does.
            request.close_connection = True
            if kind == "half":
                request.send_response(200)
                request.send_header("Content-Length", "100000")
                request.end_headers()
                request.wfile.write(b"\0" * 5000)
        elif kind == "to":  # A redirect, wherever the test says.
            answer(request, 302, Location=self.pages[name]["location"])
        elif kind == "text":  # As a manifest the test wrote.
            answer(request, 200, self.pages[name]["text"].encode())
        elif kind == "endless":  # Never says how much there is.
            request.send_response(200)
            request.send_header("Connection", "close")
            request.end_headers()
            request.close_connection = True
            try:
                while True:
                    request.wfile.write(b"\0" * 65536)
                    time.sleep(0.01)
            except OSError:
                pass
        else:
            answer(request, 200, (Media.folder() / name).read_bytes())


@dataclass(frozen=True)
class Brought:
    """What the program said of one step of a page job."""

    step: int
    said: str
    address: str | None
    content_type: str | None
    body: bytes


class FakeApp(_Server):
    """The app's side of the contract (backend.md "links"): one job at a time, as the test sets it."""

    def __init__(self):
        self.jobs: list[dict] = []
        self.said: list[tuple[str, object]] = []
        self.kept: bytes | None = None
        self.pages: list[tuple[dict, list[dict], str]] = []  # A first step, those after it, the end.
        self.page_under_way: tuple[list[dict], str] = ([], "")
        self.brought: list[Brought] = []
        # Answers to give instead, by the call's last word: statuses, used up one by one.
        self.instead: dict[str, list[int]] = {}
        self.elsewhere = ""  # Where a redirect among them leads.
        self.wrong_keys = 0
        super().__init__(self._answer)

    def job(self, address: str, max_seconds: int | None = 600, max_bytes: int = 50_000_000) -> None:
        number = len(self.jobs) + len(self.said) + 1
        self.jobs.append(
            {
                "id": f"00000000-0000-4000-8000-{number:012}",
                "address": address,
                "maxSeconds": max_seconds,
                "maxBytes": max_bytes,
            }
        )

    def page(
        self,
        *addresses: str | None,
        headers: dict[str, str] | None = None,
        max_bytes: int = 5_000_000,
        end: str = "KEPT",
    ) -> None:
        """A page job that asks for these, one after another; `None`: only to go on."""
        number = len(self.pages) + len(self.brought) + 1
        first, *rest = [
            {
                "id": f"00000000-0000-4000-9000-{number:012}",
                "step": step,
                "address": address,
                "headers": headers or {},
                "maxBytes": max_bytes if address else 0,
            }
            for step, address in enumerate(addresses, 1)
        ]
        self.pages.append((first, rest, end))

    @property
    def results(self) -> list[object]:
        return [value for what, value in self.said if what == "result"]

    def _answer(self, request) -> None:
        body = request.rfile.read(int(request.headers.get("Content-Length") or 0))
        if request.headers.get("Authorization") != "Bearer " + KEY:
            self.wrong_keys += 1
            answer(request, 401, b'{"code":"downloader_key.invalid","params":{}}')
            return
        what = request.path.rsplit("/", 1)[1]
        if self.instead.get(what):
            answer(request, self.instead[what].pop(0), b"{}", Location=self.elsewhere)
        elif request.path == "/api/downloader/jobs":
            if self.jobs:
                answer(request, 200, json.dumps(self.jobs.pop(0)).encode())
            else:
                answer(request, 204)
        elif request.path == "/api/downloader/pages":
            if self.pages:
                first, *self.page_under_way = self.pages.pop(0)
                answer(request, 200, json.dumps(first).encode())
            else:
                answer(request, 204)
        elif request.path.startswith("/api/downloader/pages/"):
            told = request.headers
            self.brought.append(
                Brought(
                    int(what),
                    told["Site-Answer"],
                    told.get("Site-Address"),
                    told.get("Site-Content-Type"),
                    body,
                )
            )
            rest, end = self.page_under_way
            said = {"next": rest.pop(0), "result": None} if rest else {"next": None, "result": end}
            answer(request, 200, json.dumps(said).encode())
        elif what == "video":
            self.kept = body
            self.said.append((what, request.path.split("/")[-2]))
            answer(request, 204)
        else:
            self.said.append((what, json.loads(body)["result" if what == "result" else "video"]))
            answer(request, 204)
