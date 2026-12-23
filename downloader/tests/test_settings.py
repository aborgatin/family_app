import unittest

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


if __name__ == "__main__":
    unittest.main()
