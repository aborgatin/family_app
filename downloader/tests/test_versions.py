"""`update`: a newer yt-dlp beside the installed one. pip gets a package of the test's own."""

import io
import shutil
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

from family_downloader import versions


class VersionsTest(unittest.TestCase):
    def setUp(self):
        self.data = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.data)
        self.installed = versions.in_use(self.data)

    def wheel(self, version: str, says: str | None = None) -> str:
        """A yt-dlp that only says its version, as pip installs one."""
        import zipfile

        file = self.data / f"yt_dlp-{version}-py3-none-any.whl"
        info = f"yt_dlp-{version}.dist-info"
        with zipfile.ZipFile(file, "w") as wheel:
            wheel.writestr("yt_dlp/__init__.py", "")
            wheel.writestr("yt_dlp/__main__.py", f"print({says or version!r})")
            wheel.writestr(f"{info}/METADATA", f"Metadata-Version: 2.1\nName: yt-dlp\nVersion: {version}\n")
            wheel.writestr(f"{info}/WHEEL", "Wheel-Version: 1.0\nRoot-Is-Purelib: true\nTag: py3-none-any\n")
            wheel.writestr(f"{info}/RECORD", "")
        return str(file)

    def update(self, wheel: str) -> tuple[int, str]:
        said = io.StringIO()
        with redirect_stdout(said), redirect_stderr(said):
            code = versions.update(self.data, (wheel,))
        return code, said.getvalue()

    def test_without_an_update_the_installed_one_is_used(self):
        self.assertIsNone(versions.newest(self.data))
        self.assertRegex(self.installed, r"^20\d\d\.")

    def test_a_newer_one_is_used_from_the_next_download(self):
        code, said = self.update(self.wheel("2090.1.2"))
        self.assertEqual((0, f"yt-dlp {self.installed} → 2090.1.2\n"), (code, said))
        self.assertEqual(self.data / "yt-dlp" / "2090.1.2", versions.newest(self.data))

        self.update(self.wheel("2090.1.10"))
        self.update(self.wheel("2091.1.1"))
        self.assertEqual("2091.1.1", versions.in_use(self.data))
        # The one before it may be in use by a download just now; no older one is kept.
        kept = {f.name for f in (self.data / "yt-dlp").iterdir()}
        self.assertEqual({"2090.1.10", "2091.1.1"}, kept)

        self.assertEqual((0, "yt-dlp 2091.1.1 is the newest already\n"), self.update(self.wheel("2091.1.1")))

    def test_the_images_own_wins_once_it_is_newer(self):
        (self.data / "yt-dlp" / "2020.1.1").mkdir(parents=True)
        self.assertIsNone(versions.newest(self.data))
        self.assertEqual(self.installed, versions.in_use(self.data))

    def test_a_failed_update_leaves_the_one_in_use(self):
        for wheel in (str(self.data / "missing.whl"), self.wheel("2092.1.1", says="nonsense")):
            code, said = self.update(wheel)
            self.assertEqual(1, code)
            self.assertIn(f"{self.installed} stays in use", said)
            self.assertEqual([], list((self.data / "yt-dlp").iterdir()))


if __name__ == "__main__":
    unittest.main()
