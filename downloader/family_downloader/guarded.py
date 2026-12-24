"""yt-dlp, kept from reaching anything but the public internet.

A saved address is a stranger's text, and so is where the site behind it redirects to. yt-dlp has no
rule about private addresses, so it runs with an audit hook, which no later import can take away:
every connection of this process goes to a public address, checked as the IP it really goes to, and
it starts no program but ffmpeg, which is given no address to fetch and reads no list of files. At home no container stands
around it: this alone keeps it from the router and the other devices there, and from tools the
computer happens to have, some of which yt-dlp would use. Started as a process of its own, with none
of the downloader's settings in its environment.
"""

import ipaddress
import os
import re
import resource
import subprocess
import sys
import threading
import time
from collections.abc import Collection, Sequence

# What a file here may be, for ffmpeg: never a list of other files (HLS, DASH), which could name the
# computer's own.
READABLE = ("-format_whitelist", "mov,mp4,m4a,3gp,3g2,mj2,mpegts,aac")

# The IPv6 internet; the rest is for networks of one's own, or an IPv4 address written otherwise.
_IPV6 = ipaddress.ip_network("2000::/3")
_6TO4 = ipaddress.ip_network("2002::/16")
_NAT64 = ipaddress.ip_network("64:ff9b::/96")
_PROGRAMS = {"ffmpeg", "ffprobe"}
# In MB: ten times what it needs, and less than the container has.
_MAX_MEMORY = 600
_WITH_A_SITE = re.compile(r"[a-z][a-z0-9+.-]*://", re.IGNORECASE)


class Refused(OSError):
    """An `OSError`, so that yt-dlp reports it as any connection that fails."""


def is_public(address: str) -> bool:
    try:
        ip = ipaddress.ip_address(address.split("%")[0])
    except ValueError:
        return False  # A name: only looked up further down, unchecked.
    # Said here, as what `is_global` makes of these differs between the Pythons a Mac may have.
    if ip.version == 6:
        if ip in _NAT64:
            ip = ipaddress.IPv4Address(int(ip) & 0xFFFFFFFF)
        elif ip.ipv4_mapped:
            ip = ip.ipv4_mapped
        elif ip not in _IPV6 or ip in _6TO4:
            return False
    return ip.is_global and not ip.is_multicast


def install(allowed: Collection[tuple[str, int]] = ()) -> None:
    """`allowed` is only for the tests, whose sites are on this computer."""
    _have_ffmpeg_read_only_files()

    def check(event: str, arguments: tuple) -> None:
        if event in ("socket.connect", "socket.sendto", "socket.sendmsg"):
            address = arguments[1]
            if event == "socket.sendmsg" and address is None:
                return  # It goes where the socket was connected to.
            if not isinstance(address, tuple) or (
                tuple(address[:2]) not in allowed and not is_public(str(address[0]))
            ):
                raise Refused("not a public address")
        elif event in ("subprocess.Popen", "os.exec", "os.posix_spawn", "os.system"):
            if event == "os.system" or os.path.basename(os.fsdecode(arguments[0])) not in _PROGRAMS:
                raise Refused("no other program runs")
            command = arguments[1]
            words = [command] if isinstance(command, str | bytes) else command
            for word in words:
                text = word.decode(errors="replace") if isinstance(word, bytes) else str(word)
                if _WITH_A_SITE.search(text):
                    raise Refused("no other program fetches addresses")

    sys.addaudithook(check)


def _have_ffmpeg_read_only_files() -> None:
    """Adds `READABLE` for every file ffmpeg reads: yt-dlp has options for some of its steps only."""
    start = subprocess.Popen.__init__

    def guarded_start(self, args, *more, **named) -> None:
        start(self, args if isinstance(args, str | bytes) else _only_files(args), *more, **named)

    subprocess.Popen.__init__ = guarded_start


def _only_files(command: Sequence) -> Sequence:
    program = os.path.basename(os.fsdecode(command[0]))
    if program == "ffprobe":
        return [command[0], *READABLE, *command[1:]]
    if program == "ffmpeg":
        return [word for c in command for word in ((*READABLE, c) if c == "-i" else (c,))]
    return command


def limit_memory(megabytes: int = _MAX_MEMORY) -> None:
    """Ends this process when it takes more: macOS has no limit to set, and a page may never end."""
    unit = 1 if sys.platform == "darwin" else 1024
    most = megabytes * 1_000_000

    def watch() -> None:
        while resource.getrusage(resource.RUSAGE_SELF).ru_maxrss * unit < most:
            time.sleep(0.25)
        os.write(2, b"\nERROR: too much memory\n")
        os._exit(1)

    threading.Thread(target=watch, daemon=True).start()


if __name__ == "__main__":
    install()
    limit_memory()
    import yt_dlp

    yt_dlp.main(sys.argv[1:])
