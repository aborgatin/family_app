"""Chooses from what a source offers: H.264 with AAC, up to 720p, never to be transcoded."""

from collections.abc import Mapping
from typing import Any

from .app import Result

Format = Mapping[str, Any]

MAX_SIDE = 720  # The shorter side: a video held upright is 720 x 1280.

# What yt-dlp downloads itself; the rest would have ffmpeg fetch addresses.
PROTOCOLS = {"http", "https", "m3u8_native", "http_dash_segments"}

# A size the site only estimates counts when it is this far over.
ESTIMATE_ROOM = 1.2


def choose(info: Mapping[str, Any], max_bytes: int) -> list[Format] | Result:
    """The one format to download, or the video and the sound to join; else why there is none.

    The best that fits into `max_bytes` as far as the source tells; a source that doesn't say what a
    format holds (Instagram, X) is believed last, and the file is checked once it is here.
    """
    formats = [f for f in info.get("formats") or [] if isinstance(f, Mapping)]
    if formats and all(_none(f, "vcodec") for f in formats) and any(_sound(f) for f in formats):
        return Result.NOT_VIDEO  # Only sound: a podcast, a song.
    usable = [f for f in formats if not f.get("has_drm") and f.get("protocol") in PROTOCOLS]
    sounds = sorted((f for f in usable if _none(f, "vcodec") and _aac(f)), key=_sound_rank)
    silent = not any(_sound(f) for f in formats)

    choices: list[list[Format]] = []
    for video in sorted(filter(_video, usable), key=_video_rank, reverse=True):
        if not _none(video, "acodec"):
            choices.append([video])
        elif sounds:
            choices.append([video, sounds[-1]])
        elif silent:
            choices.append([video])
    if not choices:
        return Result.FAILED
    return next((c for c in choices if not _too_large(c, max_bytes)), Result.TOO_LARGE)


def _none(f: Format, codec: str) -> bool:
    return f.get(codec) == "none"


def _sound(f: Format) -> bool:
    return f.get("acodec") not in (None, "none")


def _aac(f: Format) -> bool:
    codec = str(f.get("acodec") or "").lower()
    # mp4a.69 and mp4a.6b are MP3, as is mp4a.40.34.
    return codec == "aac" or codec == "mp4a" or (
        codec.startswith("mp4a.40") and codec != "mp4a.40.34"
    )


def _h264(f: Format) -> bool:
    return str(f.get("vcodec") or "").lower().startswith(("avc1", "h264"))


def _untold(f: Format) -> bool:
    return f.get("vcodec") is None and f.get("ext") == "mp4"


def _side(f: Format) -> int | None:
    sides = [f[s] for s in ("width", "height") if isinstance(f.get(s), int) and f[s] > 0]
    return min(sides) if sides else None


def _video(f: Format) -> bool:
    side = _side(f)
    sound_fits = _none(f, "acodec") or f.get("acodec") is None or _aac(f)
    return (_h264(f) or _untold(f)) and sound_fits and (side is None or side <= MAX_SIDE)


def _video_rank(f: Format) -> tuple:
    return (_h264(f), _side(f) or 0, f.get("tbr") or 0)


def _sound_rank(f: Format) -> tuple:
    # The original before a dubbed one, as yt-dlp ranks them; as recorded before "stable volume".
    return (
        f.get("language_preference") or -1,
        "drc" not in str(f.get("format_id") or ""),
        f.get("abr") or f.get("tbr") or 0,
    )


def _too_large(choice: list[Format], max_bytes: int) -> bool:
    if all(f.get("filesize") for f in choice):
        return sum(f["filesize"] for f in choice) > max_bytes
    told = sum(f.get("filesize") or f.get("filesize_approx") or 0 for f in choice)
    return told > max_bytes * ESTIMATE_ROOM
