"""`python -m family_downloader` runs the downloader; `… update` gets the newest yt-dlp."""

import logging
import os
import signal
import sys
import threading

from . import versions
from .app import App
from .jobs import Downloader
from .pages import Pages
from .settings import Settings, SettingsError


def main(arguments: list[str]) -> int:
    logging.basicConfig(
        level=logging.INFO, stream=sys.stdout, format="%(asctime)s %(levelname)s %(message)s"
    )
    if arguments == ["update"]:
        return versions.update(Settings.data_folder(os.environ))
    if arguments:
        print("usage: python -m family_downloader [update]", file=sys.stderr)
        return 2
    try:
        settings = Settings.of(os.environ)
    except SettingsError as e:
        logging.error("%s", e)
        return 1
    stop = threading.Event()
    for number in (signal.SIGTERM, signal.SIGINT):
        signal.signal(number, lambda *_: stop.set())
    app = App(settings.app_url, settings.key)
    pages = threading.Thread(target=Pages(settings, app, stop).run, daemon=True)
    pages.start()
    Downloader(settings, app, stop).run()
    pages.join(10)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
