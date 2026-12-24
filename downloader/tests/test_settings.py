import os
import tempfile
import unittest
from pathlib import Path

from family_downloader.settings import Settings, SettingsError

KEY = "a-key-only-for-tests"


class SettingsTest(unittest.TestCase):
    def test_the_address_and_the_key_are_needed(self):
        settings = Settings.of({"DOWNLOADER_APP_URL": "https://a.example/", "DOWNLOADER_KEY": KEY})
        self.assertEqual(("https://a.example", KEY), (settings.app_url, settings.key))
        self.assertNotIn(KEY, repr(settings))
        for environment, named in (
            ({"DOWNLOADER_APP_URL": "https://a.example"}, "DOWNLOADER_KEY"),
            ({"DOWNLOADER_KEY": " "}, "DOWNLOADER_KEY"),
            ({"DOWNLOADER_KEY": KEY + "\nX: y"}, "DOWNLOADER_KEY"),
            ({"DOWNLOADER_KEY": KEY}, "DOWNLOADER_APP_URL"),
            ({"DOWNLOADER_KEY": KEY, "DOWNLOADER_APP_URL": "http://a.example"}, "https"),
        ):
            with self.subTest(environment):
                with self.assertRaises(SettingsError) as raised:
                    Settings.of(environment)
                self.assertIn(named, str(raised.exception))
                self.assertNotIn(KEY, str(raised.exception))

    def test_the_key_can_be_in_a_file_only_its_owner_reads(self):
        with tempfile.TemporaryDirectory() as folder:
            file = Path(folder) / "key"
            environment = {
                "DOWNLOADER_APP_URL": "https://a.example",
                "DOWNLOADER_KEY_FILE": str(file),
            }
            with self.assertRaisesRegex(SettingsError, "DOWNLOADER_KEY_FILE can't be read"):
                Settings.of(environment)
            file.write_text(KEY + "\n")
            for mode in (0o640, 0o604, 0o620):
                os.chmod(file, mode)
                with self.subTest(oct(mode)), self.assertRaises(SettingsError) as raised:
                    Settings.of(environment)
                self.assertIn("chmod 600", str(raised.exception))
                self.assertNotIn(KEY, str(raised.exception))
            os.chmod(file, 0o600)
            self.assertEqual(KEY, Settings.of(environment).key)


if __name__ == "__main__":
    unittest.main()
