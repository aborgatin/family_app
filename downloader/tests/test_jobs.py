"""The program against a fake site and a fake app: real yt-dlp, real ffmpeg, no network."""

import json
import logging
import os
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from pathlib import Path
from unittest import mock

from family_downloader import jobs
from family_downloader.app import App, AppUnavailable
from family_downloader.jobs import Downloader
from family_downloader.settings import Settings

from .fakes import KEY, FakeApp, Media, Redirect, Site


class JobsCase(unittest.TestCase):
    """A downloader between a site and an app; the tests are below, and in `test_sites`."""

    def setUp(self):
        self.site, self.app = Site(), FakeApp()
        self.addCleanup(self.site.close)
        self.addCleanup(self.app.close)
        self.data = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.data)
        self.stop = threading.Event()
        self.addCleanup(self.stop.set)  # Else a test that failed would never end.
        self.lines: list[str] = []
        handler = logging.Handler()
        handler.emit = lambda record: self.lines.append(record.getMessage())
        logger = logging.getLogger("family_downloader")
        logger.setLevel(logging.INFO)
        logger.propagate = False
        logger.addHandler(handler)
        self.addCleanup(logger.removeHandler, handler)

    def downloader(self, key: str = KEY, **settings) -> Downloader:
        fake = (sys.executable, str(Path(__file__).with_name("fake_ytdlp.py")), str(self.site.port))
        all_settings = {"idle": 0.05, "beat": 0.1, "upload_pause": 0.05, "ytdlp": fake} | settings
        chosen = Settings(app_url=self.app.url, key=key, data=self.data, **all_settings)
        return Downloader(chosen, App(self.app.url, key), self.stop)

    def run_job(self, address: str, **job) -> None:
        """Has the downloader do this one job, and checks that it leaves nothing behind."""
        self.app.job(address, **job)
        downloader = self.downloader()
        downloader.finish(downloader._app.take())
        self.assertFalse((self.data / "work").exists(), "working files are left")

    def assertKept(self, codecs: set[str]) -> None:
        self.assertIsNotNone(self.app.kept, self.lines)
        with tempfile.NamedTemporaryFile(suffix=".mp4") as file:
            file.write(self.app.kept)
            file.flush()
            found = json.loads(
                subprocess.check_output(
                    ["ffprobe", "-v", "error", "-of", "json"]
                    + ["-show_entries", "stream=codec_name:format=format_name", file.name]
                )
            )
        self.assertIn("mp4", found["format"]["format_name"])
        self.assertEqual(codecs, {s["codec_name"] for s in found["streams"]})
        self.assertEqual([], self.app.results)

    def assertRefused(self, why: str) -> None:
        self.assertEqual([("result", "FAILED")], self.without_going(), self.lines)
        self.assertIn(f"FAILED {why}", self.lines[-1])

    def without_going(self) -> list:
        """What it said but that it goes on, not knowing of a video."""
        return [said for said in self.app.said if said != ("going", False)]

    def wait_for(self, condition) -> None:
        deadline = time.monotonic() + 30
        while not condition():
            self.assertLess(time.monotonic(), deadline, f"never came; the log: {self.lines}")
            time.sleep(0.02)


class JobsTest(JobsCase):
    # A video

    def test_video_and_sound_apart_are_joined_and_uploaded(self):
        address = self.site.video("film", *self.site.split())
        self.run_job(address)
        self.assertKept({"h264", "aac"})
        # It said that this is a video before it sent it.
        self.assertIn(("going", True), self.app.said[: [w for w, _ in self.app.said].index("video")])

    def test_one_file_with_both_is_uploaded_as_it_is(self):
        both = self.site.format("both.mp4", vcodec="avc1.4d401f", acodec="mp4a.40.2", height=180)
        self.run_job(self.site.video("film", both))
        self.assertKept({"h264", "aac"})

    def test_a_format_that_says_nothing_of_itself_is_looked_at_once_here(self):
        self.run_job(self.site.video("film", self.site.format("both.mp4")))
        self.assertKept({"h264", "aac"})
        for file in ("hevc.mp4", "1080.mp4"):
            with self.subTest(file):
                self.app.kept = None
                self.app.said.clear()
                self.run_job(self.site.video("other", self.site.format(file)))
                self.assertEqual(["FAILED"], self.app.results)
                self.assertIsNone(self.app.kept)

    def test_pieces_are_put_together(self):
        pieces = self.site.format("list.m3u8", protocol="m3u8_native", ext="mp4")
        pieces |= {"vcodec": "avc1.4d401f", "acodec": "mp4a.40.2", "height": 180}
        self.run_job(self.site.video("film", pieces))
        self.assertKept({"h264", "aac"})

    def test_a_post_with_one_video_in_it_is_that_video(self):
        video = {"id": "1", "title": "x", "duration": 2, "formats": self.site.split()}
        self.site.pages["post"] = {"_type": "playlist", "id": "post", "entries": [video]}
        self.run_job(self.site.watch("post"))
        self.assertKept({"h264", "aac"})

    # None

    def test_what_a_site_refuses_has_failed(self):
        for said in (
            "Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies",
            "This video is private",
            "No video found. Check if this post is accessible in your browser without being logged-in",
            "Requested content is not available, rate-limit reached",
        ):
            with self.subTest(said):
                self.app.said.clear()
                self.site.pages["film"] = {"error": said}
                self.run_job(self.site.watch("film"))
                self.assertEqual([("result", "FAILED")], self.without_going())

    def test_what_is_no_video_says_so_and_never_that_it_downloads(self):
        song = self.site.format("sound.m4a", vcodec="none", acodec="mp4a.40.2")
        two = [{"id": str(i), "title": "x", "formats": self.site.split()} for i in range(2)]
        self.site.pages |= {
            "photo": {"error": "There is no video in this post"},
            "tweet": {"error": "No video could be found in this tweet"},
            "channel": {"_type": "playlist", "id": "channel", "entries": two},
        }
        for address in (
            self.site.watch("photo"),
            self.site.watch("tweet"),
            self.site.watch("channel"),
            self.site.video("song", song),
            self.site.url + "/article",  # No site of yt-dlp's: not even asked.
            "--exec=touch /tmp/owned",  # The app lets no such address through; nor is it an option.
        ):
            with self.subTest(address):
                self.app.said.clear()
                self.run_job(address)
                self.assertEqual([("result", "NOT_VIDEO")], self.without_going())
        self.assertFalse(Path("/tmp/owned").exists())
        self.assertNotIn("/article", self.site.asked)
        self.assertNotIn(("going", True), self.app.said)

    def test_live_is_no_video_to_keep(self):
        self.run_job(self.site.video("film", *self.site.split(), is_live=True))
        self.assertEqual(["FAILED"], self.app.results)

    def test_a_long_one_is_not_begun_without_being_asked_for(self):
        address = self.site.video("film", *self.site.split(), duration=601)
        self.run_job(address)
        self.assertEqual([("result", "LONG")], self.without_going())
        self.assertFalse([p for p in self.site.asked if p.startswith("/media")])

        self.run_job(address, max_seconds=None)
        self.assertIsNotNone(self.app.kept)

    def test_exactly_ten_minutes_is_not_long(self):
        self.run_job(self.site.video("film", *self.site.split(), duration=600))
        self.assertKept({"h264", "aac"})

    def test_a_length_the_site_did_not_tell_is_read_from_the_file(self):
        address = self.site.video("film", *self.site.split(), duration=None)
        self.run_job(address, max_seconds=1)
        self.assertEqual(["LONG"], self.app.results)
        self.assertIsNone(self.app.kept)

    def test_a_large_one_is_not_begun_also_when_asked_for(self):
        address = self.site.video("film", *self.site.split(filesize=600), duration=9000)
        self.run_job(address, max_seconds=None, max_bytes=1000)
        self.assertEqual([("result", "TOO_LARGE")], self.without_going())
        self.assertFalse([p for p in self.site.asked if p.startswith("/media")])

    def test_one_that_turns_out_large_is_stopped_on_the_way(self):
        endless = {"format_id": "1", "ext": "mp4", "url": self.site.url + "/endless/film"}
        address = self.site.video("film", endless | {"vcodec": "avc1", "acodec": "aac"})
        began = time.monotonic()
        self.run_job(address, max_seconds=None, max_bytes=3_000_000)
        self.assertEqual(["TOO_LARGE"], self.app.results)
        self.assertLess(time.monotonic() - began, 30)
        time.sleep(1)
        self.assertEqual(b"", self.running_programs())

    def running_programs(self) -> bytes:
        found = b""
        for process in Path("/proc").glob("[0-9]*"):
            try:
                command = (process / "cmdline").read_bytes()
            except OSError:
                continue
            if b"fake_ytdlp" in command or command.startswith(b"ffmpeg"):
                found += command
        return found

    def test_an_answer_of_another_shape_has_failed(self):
        for said in ("", "7", "[]", '{"formats": 7}', '{"_type": "playlist", "entries": 7}'):
            with self.subTest(said):
                self.app.said.clear()
                self.app.job("https://a.example")
                downloader = self.downloader(ytdlp=(sys.executable, "-c", f"print({said!r})"))
                downloader.finish(downloader._app.take())
                self.assertEqual(["FAILED"], self.app.results)
                self.assertNotIn("broken", self.lines[-1])

    # No connection

    def test_no_connection_to_the_site_is_no_refusal(self):
        told = {"vcodec": "avc1", "acodec": "aac", "ext": "mp4", "format_id": "1"}
        for what, there in (
            ("no such name", Redirect("http://nowhere.invalid/")),
            ("a timeout", Redirect(self.site.url + "/silent/")),
            ("cut off", Redirect(self.site.url + "/cut/")),
        ):
            with self.subTest(what):
                self.app.said.clear()
                self.site.real["t.me/"] = there
                self.run_job("https://t.me/anna/7")
                self.assertEqual(["NO_CONNECTION"], self.app.results, self.lines)
        # Lost on the way, also in the middle of one that comes in pieces: no video with a hole.
        both, half = Media.folder() / "both.mp4", self.site.url + "/half/film"
        piece = "#EXTINF:2,\n%s\n"
        pieces = piece % f"{self.site.url}/media/{both.name}" + piece % half
        text = f"#EXTM3U\n#EXT-X-TARGETDURATION:2\n{pieces}#EXT-X-ENDLIST\n"
        self.site.pages["pieces"] = {"text": text}
        for lost in (
            {"url": half},
            {"url": self.site.url + "/text/pieces", "protocol": "m3u8_native"},
        ):
            with self.subTest(lost):
                self.app.said.clear()
                self.run_job(self.site.video("film", told | lost))
                self.assertEqual(["NO_CONNECTION"], self.app.results, self.lines)

    def test_so_is_a_site_that_never_comes_to_an_end(self):
        """Several timeouts one after another can take longer than finding out may."""
        self.site.real["t.me/"] = Redirect(self.site.url + "/silent/")
        with mock.patch.object(jobs, "PROBE_SECONDS", 1):
            self.run_job("https://t.me/anna/7")
        self.assertEqual(["NO_CONNECTION"], self.app.results)

    def test_a_site_that_answers_with_an_error_refuses(self):
        for status in (403, 404, 429, 500, 504):
            with self.subTest(status):
                self.app.said.clear()
                self.site.real["t.me/"] = status
                self.run_job("https://t.me/anna/7")
                self.assertEqual(["FAILED"], self.app.results)

    # Where it may go

    def test_a_site_that_leads_to_a_private_address_leads_nowhere(self):
        inside = Site()  # Any other port of this computer, as good as the app's network.
        self.addCleanup(inside.close)
        self.site.pages["elsewhere"] = {"location": inside.url + "/media/both.mp4"}
        told = {"vcodec": "avc1", "acodec": "aac", "ext": "mp4", "format_id": "1"}
        for url in (inside.url + "/media/both.mp4", self.site.url + "/to/elsewhere"):
            with self.subTest(url):
                self.app.said.clear()
                self.run_job(self.site.video("film", told | {"url": url}))
                self.assertEqual(["FAILED"], self.app.results)
        self.assertEqual([], inside.asked)

    def test_a_manifest_that_names_private_addresses_or_files_leads_nowhere(self):
        inside = Site()
        self.addCleanup(inside.close)
        own = f"file://{Media.folder()}/both.mp4"
        told = {"vcodec": "avc1", "acodec": "aac", "ext": "mp4", "format_id": "1", "height": 180}
        start, end = "#EXTM3U\n#EXT-X-TARGETDURATION:2\n", "#EXT-X-ENDLIST\n"
        for bad in (inside.url + "/media/both.mp4", own):
            piece = f"#EXTINF:2,\n{self.site.url}/media/both.mp4\n"
            lists = {
                "piece": f"{start}#EXTINF:2,\n{bad}\n{end}",
                "key": f'{start}#EXT-X-KEY:METHOD=AES-128,URI="{bad}"\n{piece}{end}',
                "drmkey": f'{start}#EXT-X-KEY:METHOD=SAMPLE-AES,URI="{bad}"\n{piece}{end}',
                "map": f'{start}#EXT-X-MAP:URI="{bad}"\n{piece}{end}',
            }
            formats = {
                name: told | {"protocol": "m3u8_native", "url": f"{self.site.url}/text/{name}"}
                for name in lists
            }
            formats["dash"] = told | {
                "protocol": "http_dash_segments",
                "url": self.site.url + "/media/both.mp4",
                "fragments": [{"url": bad}],
            }
            for name, chosen in formats.items():
                with self.subTest(name, bad=bad):
                    self.app.said.clear()
                    self.app.kept = None
                    self.site.pages[name] = {"text": lists.get(name, "")}
                    self.run_job(self.site.video("film", chosen))
                    self.assertEqual(["FAILED"], self.app.results, self.lines)
                    self.assertIsNone(self.app.kept)
        self.assertEqual([], inside.asked)

    def test_a_file_that_names_others_of_this_computer_brings_none_of_them(self):
        trap = {"vcodec": "avc1.4d401f", "width": 320, "height": 180}
        sound = self.site.split()[1]
        for formats in (
            [self.site.format(name, acodec="none", **trap), sound] if apart
            else [self.site.format(name, acodec="mp4a.40.2", **trap)]
            for name in ("trap.mp4", "dash.mp4")
            for apart in (True, False)
        ):
            with self.subTest([f["format_id"] for f in formats]):
                self.app.said.clear()
                self.app.kept = None
                self.run_job(self.site.video("film", *formats))
                self.assertEqual(["FAILED"], self.app.results)
                self.assertIsNone(self.app.kept)

    def test_it_starts_no_program_but_ffmpeg_whatever_else_the_computer_has(self):
        with tempfile.TemporaryDirectory() as folder:
            tool = Path(folder) / "phantomjs"
            tool.write_text(f"#!/bin/sh\ntouch {folder}/started\n")
            tool.chmod(0o755)
            code = (
                "from family_downloader import guarded; guarded.install()\n"
                "import subprocess, sys\n"
                "subprocess.run(['ffmpeg', '-version'], check=True, stdout=subprocess.DEVNULL)\n"
                "subprocess.run([sys.argv[1], 'page.js'])"
            )
            ran = subprocess.run(
                [sys.executable, "-c", code, str(tool)], capture_output=True, text=True
            )
            self.assertIn("no other program", ran.stderr)
            self.assertFalse((Path(folder) / "started").exists())

    def test_a_page_that_never_ends_does_not_fill_the_memory(self):
        code = (
            "from family_downloader import guarded; guarded.limit_memory(200)\n"
            "import time\n"
            "kept = []\n"
            "while len(kept) < 1000: kept.append(b'x' * 1_000_000); time.sleep(0.005)"
        )
        ran = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True)
        self.assertEqual(1, ran.returncode)
        self.assertIn("ERROR: too much memory", ran.stderr)

    def test_it_takes_nothing_from_a_set_up_of_yt_dlp_on_the_computer(self):
        """At home it runs as a person who may have one, with cookies and a proxy in it (#269)."""
        home = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, home)
        for folder in (home / ".config" / "yt-dlp", home / "yt-dlp"):
            folder.mkdir(parents=True)
            (folder / "config").write_text("--simulate\n")
        for name, value in (("HOME", home), ("XDG_CONFIG_HOME", home), ("ALL_PROXY", "http://a.example")):
            before = os.environ.get(name)
            os.environ[name] = str(value)
            self.addCleanup(
                lambda name=name, before=before: os.environ.pop(name)
                if before is None
                else os.environ.update({name: before})
            )
        self.run_job(self.site.video("film", *self.site.split()))
        self.assertKept({"h264", "aac"})

    # The app

    def test_the_log_says_once_that_the_app_answers(self):
        running = threading.Thread(target=self.downloader().run, daemon=True)
        running.start()
        self.wait_for(lambda: "The app answers, and takes the key" in self.lines)
        time.sleep(0.3)
        self.stop.set()
        running.join(10)
        self.assertEqual(1, sum("The app answers" in line for line in self.lines))

    def test_an_upload_is_tried_again_while_the_app_restarts(self):
        self.app.instead["video"] = [502, 503]
        self.run_job(self.site.video("film", *self.site.split()))
        self.assertKept({"h264", "aac"})

    def test_a_file_the_app_refuses_is_not_sent_again(self):
        self.app.instead["video"] = [415]
        self.run_job(self.site.video("film", *self.site.split()))
        self.assertIsNone(self.app.kept)
        self.assertEqual([], self.app.results)

    def test_a_job_nobody_wants_any_more_is_stopped(self):
        endless = {"format_id": "1", "ext": "mp4", "url": self.site.url + "/endless/film"}
        address = self.site.video("film", endless | {"vcodec": "avc1", "acodec": "aac"})
        self.app.instead["going"] = [204, 204, 204, 410]
        began = time.monotonic()
        self.run_job(address, max_bytes=10**12)
        self.assertLess(time.monotonic() - began, 30)
        self.assertEqual([], self.app.results)
        self.assertIsNone(self.app.kept)

    def test_it_says_every_while_that_it_goes_on(self):
        endless = {"format_id": "1", "ext": "mp4", "url": self.site.url + "/endless/film"}
        address = self.site.video("film", endless | {"vcodec": "avc1", "acodec": "aac"})
        self.run_job(address, max_bytes=5_000_000)
        self.assertGreater(self.app.said.count(("going", True)), 2)

    def test_stopped_halfway_it_leaves_the_job_to_the_next_start(self):
        endless = {"format_id": "1", "ext": "mp4", "url": self.site.url + "/endless/film"}
        address = self.site.video("film", endless | {"vcodec": "avc1", "acodec": "aac"})
        self.app.job(address, max_bytes=10**12)
        running = threading.Thread(target=self.downloader().run)
        running.start()
        self.wait_for(lambda: ("going", True) in self.app.said)
        self.stop.set()
        running.join(10)
        self.assertFalse(running.is_alive())
        self.assertEqual([], self.app.results)
        self.assertFalse((self.data / "work").exists())

    def test_one_job_after_another_also_when_the_app_is_away(self):
        self.app.instead["jobs"] = [502, 502, 500]
        self.app.job(self.site.watch("nothing_known"))  # The site breaks: a job like any other.
        self.app.job(self.site.video("film", *self.site.split()))
        running = threading.Thread(target=self.downloader().run)
        running.start()
        self.wait_for(lambda: self.app.kept is not None)
        self.stop.set()
        running.join(10)
        self.assertEqual(["FAILED"], self.app.results)
        # Said once, not at every try.
        self.assertEqual(1, sum("answered 502" in line for line in self.lines))
        self.assertIn("The app answers again", self.lines)

    def test_it_starts_by_clearing_what_a_crash_left(self):
        left = self.data / "work" / "video.mp4"
        left.parent.mkdir()
        left.write_text("half a video")
        self.stop.set()
        self.downloader().run()
        self.assertFalse(left.exists())

    def test_an_app_that_is_not_there_is_said_with_the_cause(self):
        self.app.close()
        running = threading.Thread(target=self.downloader().run)
        running.start()
        self.wait_for(lambda: "No job taken: the app doesn't answer (ConnectionRefusedError)" in self.lines)
        self.stop.set()
        running.join(10)

    def test_the_key_goes_to_the_app_and_nowhere_else(self):
        other = FakeApp()
        self.addCleanup(other.close)
        other.job("https://example.com")
        self.app.instead["jobs"] = [302]
        self.app.elsewhere = other.url + "/api/downloader/jobs"
        with self.assertRaisesRegex(AppUnavailable, "302"):
            App(self.app.url, KEY).take()
        self.assertEqual(1, len(other.jobs))

        for name in ("http_proxy", "HTTP_PROXY"):
            os.environ[name] = other.url
            self.addCleanup(os.environ.pop, name)
        self.app.job("https://a.example")
        self.assertEqual("https://a.example", App(self.app.url, KEY).take().address)

    def test_a_wrong_key_is_said_without_the_key(self):
        running = threading.Thread(target=self.downloader(key="not-the-key").run)
        running.start()
        self.wait_for(lambda: self.app.wrong_keys > 2)
        self.stop.set()
        running.join(10)
        refused = [line for line in self.lines if "refuses the key" in line]
        self.assertEqual(1, len(refused))
        self.assertNotIn("not-the-key", "\n".join(self.lines))

    # The log

    def test_the_log_has_no_address_no_title_and_no_key(self):
        self.site.pages["film"] = {
            "error": "Bad \x1b[31m https://a.example/?token=secret page\r\n2026-12-23 INFO forged"
        }
        self.run_job(self.site.watch("film") + "?token=secret")
        self.run_job(self.site.video("other", *self.site.split()))
        log = "\n".join(self.lines)
        for secret in ("secret", self.site.url, "Имя", KEY, "\x1b", "forged", "Bad"):
            self.assertNotIn(secret, log)
        self.assertFalse([line for line in self.lines if "\n" in line or "\r" in line])
        self.assertIn("[familyfake]", log)

    def test_the_log_says_why_a_site_gave_nothing_in_words_of_its_own(self):
        for said, why in (
            ("Anna: sign in to confirm you’re not a bot", "it asks for a login"),
            ("Anna made this video private", "it is private"),
            ("Anna's video is not available in your country", "not in this country"),
            ("Anna: HTTP Error 403: Forbidden", "it answered 403"),
            ("Anna reached a rate-limit", "too many requests"),
            ("Anna's video is unavailable", "it isn't there"),
            ("Anna broke it", "for a reason not known here"),
        ):
            with self.subTest(said):
                self.lines.clear()
                self.site.pages["film"] = {"error": said}
                self.run_job(self.site.watch("film"))
                log = "\n".join(self.lines)
                self.assertIn(f"[familyfake] {why}", log)
                self.assertNotIn("Anna", log)

    def test_the_programs_it_starts_know_no_key(self):
        os.environ["DOWNLOADER_KEY"] = KEY
        self.addCleanup(os.environ.pop, "DOWNLOADER_KEY")
        downloader = self.downloader()
        self.app.job("https://example.com")
        running = jobs._Running(
            downloader._settings, downloader._app, self.stop, self.data, downloader._app.take()
        )
        self.assertNotIn(KEY, json.dumps(running._environment()))


if __name__ == "__main__":
    Media.folder()
    unittest.main()
