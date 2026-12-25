"""Page jobs (#317) against a fake site and a fake app: the real fetching, no network."""

import os
import subprocess
import sys
import threading
import time
from pathlib import Path
from unittest import mock

from family_downloader import pages
from family_downloader.app import App
from family_downloader.pages import Pages
from family_downloader.settings import Settings

from .fakes import KEY, Redirect, Site
from .test_jobs import JobsCase

HEADERS = {"User-Agent": "FamilyApp/1", "Accept": "text/html", "Accept-Language": "ru"}


class PagesTest(JobsCase):
    def pages(self, **settings) -> Pages:
        fake = (sys.executable, str(Path(__file__).with_name("fake_fetching.py")), str(self.site.port))
        all_settings = {"idle": 0.05, "upload_pause": 0.05, "fetching": fake} | settings
        chosen = Settings(app_url=self.app.url, key=KEY, data=self.data, **all_settings)
        return Pages(chosen, App(self.app.url, KEY), self.stop)

    def run_page(self, *addresses: str | None, max_bytes: int = 5_000_000, end: str = "KEPT") -> list:
        """Has the program do one job of these steps; what it brought for each."""
        self.app.brought.clear()
        self.app.page(*addresses, headers=HEADERS, max_bytes=max_bytes, end=end)
        doing = self.pages()
        doing.finish(doing._app.take_page())
        self.assertFalse((self.data / "pages").exists(), "working files are left")
        return self.app.brought

    def real(self, name: str, said) -> str:
        self.site.real[name] = said
        return f"{self.site.url}/real/{name}"

    # What is there

    def test_it_brings_back_what_is_at_the_address(self):
        address = self.real("post", "<title>Аптечка</title>")
        [brought] = self.run_page(address)
        self.assertEqual("200", brought.said)
        self.assertEqual(address, brought.address)
        self.assertEqual("<title>Аптечка</title>".encode(), brought.body)

    def test_one_step_after_another_until_the_app_has_all(self):
        first, second = self.real("one", "1"), self.real("two", "2")
        brought = self.run_page(first, None, second)
        self.assertEqual([b"1", b"", b"2"], [one.body for one in brought])
        self.assertEqual([1, 2, 3], [one.step for one in brought])

    def test_the_site_is_told_what_the_app_says_and_nothing_of_this_computer(self):
        self.app.page(self.real("post", "x"), headers=HEADERS | {"Cookie": "a=b", "Authorization": "c"})
        doing = self.pages()
        doing.finish(doing._app.take_page())
        [told] = self.site.told
        self.assertEqual(
            HEADERS | {"Host": f"127.0.0.1:{self.site.port}", "Accept-Encoding": "identity"}, told
        )

    def test_a_proxy_of_this_computer_is_not_used(self):
        other = Site()
        self.addCleanup(other.close)
        for name in ("http_proxy", "HTTP_PROXY", "ALL_PROXY"):
            os.environ[name] = other.url
            self.addCleanup(os.environ.pop, name)
        [brought] = self.run_page(self.real("post", "x"))
        self.assertEqual("200", brought.said)
        self.assertEqual([], other.asked)

    def test_it_says_where_redirects_led_and_what_kind_it_is(self):
        there = self.real("there", "x")
        for to in (there, "/real/there", "there"):
            with self.subTest(to):
                [brought] = self.run_page(self.real("short", Redirect(to)))
                self.assertEqual(("200", there, b"x"), (brought.said, brought.address, brought.body))
        self.site.content_type = "text/html; charset=windows-1251"
        [brought] = self.run_page(there)
        self.assertEqual("text/html; charset=windows-1251", brought.content_type)

    # What isn't

    def test_a_status_is_brought_without_what_came_with_it(self):
        for status in (403, 404, 429, 503):
            with self.subTest(status):
                [brought] = self.run_page(self.real("post", status), end="FAILED")
                self.assertEqual((str(status), b""), (brought.said, brought.body))
                self.assertIn(f"it answered {status}", self.lines[-1])

    def test_nothing_that_is_not_public_is_reached(self):
        inside = Site()  # Any other port of this computer, as good as the router's.
        self.addCleanup(inside.close)
        for address in (
            inside.url + "/real/x",
            "http://localhost:%d/real/x" % inside.port,
            "http://10.0.0.1/",
            "http://[::1]:%d/real/x" % inside.port,
            self.real("away", Redirect(inside.url + "/real/x")),
            self.real("file", Redirect("file:///etc/passwd")),
            "file:///etc/passwd",
            "ftp://10.0.0.1/x",
            "http://anna:secret@127.0.0.1:%d/real/x" % self.site.port,
            "http://[broken/",
        ):
            with self.subTest(address):
                self.site.real["x"] = "x"
                [brought] = self.run_page(address, end="FAILED")
                self.assertEqual(("REFUSED", b""), (brought.said, brought.body))
                self.assertIn("it leads somewhere not public", self.lines[-1])
        self.assertEqual([], inside.asked)

    def test_an_endless_way_of_redirects_ends(self):
        [brought] = self.run_page(self.real("round", Redirect("/real/round")), end="FAILED")
        self.assertEqual("REFUSED", brought.said)
        self.assertEqual(6, len(self.site.asked))
        self.assertIn("it leads on without an end", self.lines[-1])

    def test_what_is_larger_than_the_app_takes_is_not_brought(self):
        address = self.real("post", "x" * 1000)
        self.assertEqual("200", self.run_page(address, max_bytes=1000)[0].said)
        for large in (self.real("post", "x" * 1001), self.site.url + "/endless/x"):
            with self.subTest(large):
                [brought] = self.run_page(large, max_bytes=1000, end="FAILED")
                self.assertEqual(("REFUSED", b""), (brought.said, brought.body))
                self.assertIn("it is too large", self.lines[-1])

    def test_no_connection_is_no_refusal(self):
        for name, address in (
            ("no such name", "http://nowhere.invalid/"),
            ("cut off", self.site.url + "/cut/x"),
            ("half of it", self.site.url + "/half/x"),
        ):
            with self.subTest(name):
                [brought] = self.run_page(address, end="LATER")
                self.assertEqual(("NO_CONNECTION", b""), (brought.said, brought.body))
                self.assertIn("no connection to it", self.lines[-1])

    def test_a_site_that_takes_too_long_gave_no_answer(self):
        with mock.patch.object(pages, "SECONDS", 1):
            began = time.monotonic()
            for slow in ("/silent/x", "/endless/x"):
                with self.subTest(slow):
                    [brought] = self.run_page(self.site.url + slow, max_bytes=10**9, end="LATER")
                    self.assertEqual("NO_CONNECTION", brought.said)
        self.assertLess(time.monotonic() - began, 8)

    # The app

    def test_an_answer_is_sent_again_while_the_app_restarts(self):
        self.app.instead["1"] = [502, 503]
        [brought] = self.run_page(self.real("post", "x"))
        self.assertEqual(b"x", brought.body)

    def test_a_job_nobody_wants_any_more_ends(self):
        self.app.instead["1"] = [410]
        self.assertEqual([], self.run_page(self.real("post", "x"), self.real("two", "x")))
        self.assertIn("nobody wants it any more", self.lines[-1])

    def test_an_answer_of_the_app_that_cannot_be_read_costs_the_job_only(self):
        self.app.page("http://a.example/")
        self.app.pages[0][0].pop("step")
        doing = threading.Thread(target=self.pages().run)
        doing.start()
        self.app.page(self.real("post", "x"))
        self.wait_for(lambda: self.app.brought)
        self.stop.set()
        doing.join(10)
        self.assertFalse(doing.is_alive())

    def test_stopped_halfway_it_leaves_the_job_to_the_next_start(self):
        self.app.page(self.site.url + "/endless/x", max_bytes=10**9)
        doing = threading.Thread(target=self.pages().run)
        doing.start()
        self.wait_for(lambda: self.site.asked)
        self.stop.set()
        doing.join(10)
        self.assertFalse(doing.is_alive())
        self.assertEqual([], self.app.brought)
        self.assertFalse((self.data / "pages").exists())

    def test_pages_and_videos_do_not_wait_for_each_other(self):
        """The whole program: a page is brought while a video is downloaded without an end."""
        endless = {"format_id": "1", "ext": "mp4", "url": self.site.url + "/endless/film"}
        address = self.site.video("film", endless | {"vcodec": "avc1", "acodec": "aac"})
        self.app.job(address, max_bytes=10**12)
        videos = threading.Thread(target=self.downloader().run)
        doing = threading.Thread(target=self.pages().run)
        videos.start()
        self.wait_for(lambda: ("going", True) in self.app.said)
        doing.start()
        for name in ("one", "two"):
            self.app.page(self.real(name, name))
        self.wait_for(lambda: len(self.app.brought) == 2)
        self.assertTrue(videos.is_alive())
        self.assertEqual([], self.app.results)
        self.stop.set()
        videos.join(10)
        doing.join(10)

    def test_the_program_does_both(self):
        self.app.page("http://10.0.0.1/")
        self.app.job("https://a.example/")
        environment = {
            "PATH": os.environ["PATH"],
            "DOWNLOADER_APP_URL": self.app.url,
            "DOWNLOADER_KEY": KEY,
            "DOWNLOADER_DATA": str(self.data),
        }
        command = [sys.executable, "-m", "family_downloader"]
        with subprocess.Popen(command, env=environment, stdout=subprocess.PIPE, text=True) as program:
            try:
                self.wait_for(lambda: self.app.brought and self.app.results)
            finally:
                program.terminate()
            said = program.communicate(timeout=20)[0]
        self.assertEqual(0, program.returncode)
        self.assertEqual("REFUSED", self.app.brought[0].said)
        self.assertEqual(["NOT_VIDEO"], self.app.results)
        self.assertIn("Page jobs: The app answers, and takes the key", said)
        self.assertIn("Stopped", said)

    # The log

    def test_the_log_says_how_a_job_ended_without_addresses_and_titles(self):
        address = self.real("secret-post", "<title>secret</title>")
        for end, words in (
            ("KEPT", "kept"),
            ("NOTHING", "nothing to keep there"),
            ("FAILED", "not to be had"),
            ("LATER", "later again"),
            ("NEW", "ended"),  # Of an app newer than the program.
        ):
            with self.subTest(end):
                self.lines.clear()
                self.run_page(address, end=end)
                self.assertRegex(self.lines[-1], rf"^Page job [0-9a-f-]+: {words}$")
        gone = self.real("secret-gone", 404)
        self.lines.clear()
        self.run_page(gone, address)
        self.assertIn("kept (it answered 404)", self.lines[-1])
        self.assertNotIn("secret", "\n".join(self.lines))
        self.assertNotIn(self.site.url, "\n".join(self.lines))
