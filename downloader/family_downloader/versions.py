"""Which yt-dlp is used: the image's, or a newer one `update` put into the data folder.

Sites change more often than the app is released, so yt-dlp is updated by itself. A version is a
folder of its own: a running download keeps the files it began with, and the next one starts with the
newest. The image's own wins again once it is the newer one.
"""

import logging
import re
import shutil
import subprocess
import sys
import tempfile
from importlib import metadata
from pathlib import Path

log = logging.getLogger(__name__)

_KEPT = 2


def newest(data: Path) -> Path | None:
    """The folder to import yt-dlp from, or `None`: the one installed with the program."""
    installed = _installed()
    folders = [f for f in _updates(data) if _number(f.name) > _number(installed)]
    return folders[-1] if folders else None


def in_use(data: Path) -> str:
    folder = newest(data)
    return folder.name if folder else _installed()


def update(data: Path, source: tuple[str, ...] = ("yt-dlp",)) -> int:
    """Gets the newest released yt-dlp; the exit code. A failure leaves the one in use."""
    before = in_use(data)
    parent = data / "yt-dlp"
    parent.mkdir(parents=True, exist_ok=True)
    new = Path(tempfile.mkdtemp(prefix="new-", dir=parent))
    try:
        subprocess.run(
            [sys.executable, "-m", "pip", "install", "--quiet", "--disable-pip-version-check"]
            + ["--no-cache-dir", "--no-deps", "--target", str(new), *source],
            check=True,
        )
        version = subprocess.run(
            [sys.executable, "-m", "yt_dlp", "--ignore-config", "--version"],
            check=True,
            capture_output=True,
            text=True,
            env={"PYTHONPATH": str(new), "PATH": "/usr/bin:/bin"},
        ).stdout.strip()
        if not re.fullmatch(r"[0-9.]+", version):
            raise ValueError("yt-dlp doesn't say its version")
        if _number(version) > _number(before):
            new.rename(parent / version)
    except (subprocess.CalledProcessError, OSError, ValueError) as e:
        print(f"yt-dlp wasn't updated, {before} stays in use ({type(e).__name__})", file=sys.stderr)
        return 1
    finally:
        shutil.rmtree(new, ignore_errors=True)
    for old in _updates(data)[:-_KEPT]:
        shutil.rmtree(old, ignore_errors=True)
    after = in_use(data)
    print(f"yt-dlp {after} is the newest already" if after == before else f"yt-dlp {before} → {after}")
    return 0


def _updates(data: Path) -> list[Path]:
    folders = [f for f in (data / "yt-dlp").glob("*") if re.fullmatch(r"[0-9.]+", f.name)]
    return sorted(folders, key=lambda f: _number(f.name))


def _installed() -> str:
    try:
        return metadata.version("yt-dlp")
    except metadata.PackageNotFoundError:
        return "0"


def _number(version: str) -> tuple[int, ...]:
    return tuple(int(part) for part in version.split(".") if part)
