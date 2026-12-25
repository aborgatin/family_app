"""What the operator sets, all from the environment."""

import os
import stat
import sys
from collections.abc import Mapping
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import urlsplit


class SettingsError(Exception):
    """A setting is missing or wrong; its text names it, and never holds the key."""


@dataclass(frozen=True)
class Settings:
    app_url: str
    key: str = field(repr=False)
    data: Path
    # How yt-dlp is started; the tests put their own guard and a fake site in here.
    ytdlp: tuple[str, ...] = (sys.executable, "-m", "family_downloader.guarded")
    # How one address is asked for a page job; the same for the tests.
    fetching: tuple[str, ...] = (sys.executable, "-m", "family_downloader.fetching")
    # Seconds: between two questions for a job, between two words of a running one, and between two
    # tries of an upload.
    idle: float = 15
    beat: float = 60
    upload_pause: float = 30

    @staticmethod
    def data_folder(environment: Mapping[str, str]) -> Path:
        return Path(environment.get("DOWNLOADER_DATA") or "/data")

    @classmethod
    def of(cls, environment: Mapping[str, str]) -> "Settings":
        url = environment.get("DOWNLOADER_APP_URL", "").strip().rstrip("/")
        key = environment.get("DOWNLOADER_KEY", "").strip() or _key_of_a_file(environment)
        if not key:
            raise SettingsError("DOWNLOADER_KEY is not set: the downloader is off.")
        if not key.isascii() or not key.isprintable():
            raise SettingsError("DOWNLOADER_KEY has characters no key has.")
        address = urlsplit(url)
        # The key goes along with every call.
        if address.scheme != "https" and address.hostname not in ("localhost", "127.0.0.1"):
            raise SettingsError("DOWNLOADER_APP_URL must be the app's https:// address.")
        return cls(app_url=url, key=key, data=cls.data_folder(environment))


def _key_of_a_file(environment: Mapping[str, str]) -> str:
    """The key in the owner's own file, for where the environment is written down (launchd)."""
    name = environment.get("DOWNLOADER_KEY_FILE", "")
    if not name:
        return ""
    try:
        with open(name, encoding="utf-8") as file:
            if stat.S_IMODE(os.fstat(file.fileno()).st_mode) & 0o077:
                raise SettingsError("Others can read DOWNLOADER_KEY_FILE: chmod 600 it.")
            return file.read().strip()
    except (OSError, UnicodeDecodeError) as e:
        raise SettingsError(f"DOWNLOADER_KEY_FILE can't be read ({type(e).__name__}).") from None
