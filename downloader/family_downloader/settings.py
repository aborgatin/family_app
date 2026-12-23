"""What the operator sets, all from the environment."""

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
        key = environment.get("DOWNLOADER_KEY", "").strip()
        if not key:
            raise SettingsError("DOWNLOADER_KEY is not set: the downloader is off.")
        if not key.isascii() or not key.isprintable():
            raise SettingsError("DOWNLOADER_KEY has characters no key has.")
        address = urlsplit(url)
        # The key goes along with every call.
        if address.scheme != "https" and address.hostname not in ("localhost", "127.0.0.1"):
            raise SettingsError("DOWNLOADER_APP_URL must be the app's https:// address.")
        return cls(app_url=url, key=key, data=cls.data_folder(environment))
