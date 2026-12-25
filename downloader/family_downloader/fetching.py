"""Asks one address for what is there: public addresses only, and nothing of this computer is told.

A process of its own under the guard of `guarded.py`, as yt-dlp is, so no redirect or name leads to
the router or this computer. No cookies, login or proxy: it has none and reads no settings. It knows
nothing of the sites; what to ask, and what the answer means, is the app's.

Reads `ask.json` in its folder; writes the `body` of a 200 there and, as JSON, what else there is to
say: `answer` (a status, `REFUSED` or `NO_CONNECTION`), `address` (where redirects led),
`content_type` (what the site calls the body) and `why`, in words of our own.
"""

import http.client
import json
import sys
from collections.abc import Collection
from pathlib import Path
from urllib.parse import quote, urljoin, urlsplit

from . import guarded

# As the app's own.
MAX_REDIRECTS = 5
_REDIRECTS = {301, 302, 303, 307, 308}
_CONNECTIONS = {"http": http.client.HTTPConnection, "https": http.client.HTTPSConnection}

# All that may be told to a site, whatever the app says.
_HEADERS = ("User-Agent", "Accept", "Accept-Language")

# Seconds that a site may be silent; the whole is limited from outside.
_SILENCE = 20

_NOT_PUBLIC = "it leads somewhere not public"


class _Refused(Exception):
    """Not to be asked, or not to be brought; its text is fit for the log."""


def fetch(address: str, headers: dict[str, str], max_bytes: int, body: Path) -> dict[str, str]:
    told = {name: headers[name] for name in _HEADERS if name in headers}
    try:
        for _ in range(MAX_REDIRECTS + 1):
            connection = _connection(address)
            try:
                parts = urlsplit(address)
                path = (parts.path or "/") + (f"?{parts.query}" if parts.query else "")
                connection.request("GET", path, headers=told)
                site = connection.getresponse()
                if site.status in _REDIRECTS:
                    address = _next(address, site.getheader("Location"))
                    continue
                if site.status != 200:
                    status = str(site.status)
                    return {"answer": status, "address": address, "why": f"it answered {status}"}
                body.write_bytes(_all(site, max_bytes))
                content_type = site.getheader("Content-Type") or ""
                return {"answer": "200", "address": address, "content_type": content_type}
            finally:
                connection.close()
        raise _Refused("it leads on without an end")
    except guarded.Refused:
        return {"answer": "REFUSED", "why": _NOT_PUBLIC}
    except (_Refused, http.client.InvalidURL) as e:
        return {"answer": "REFUSED", "why": str(e) if isinstance(e, _Refused) else _NOT_PUBLIC}
    except (OSError, http.client.HTTPException):
        return {"answer": "NO_CONNECTION", "why": "no connection to it"}


def _connection(address: str) -> http.client.HTTPConnection:
    try:
        parts = urlsplit(address)
        port = parts.port
    except ValueError:
        raise _Refused(_NOT_PUBLIC) from None
    if parts.scheme not in _CONNECTIONS or not parts.hostname or "@" in parts.netloc:
        raise _Refused(_NOT_PUBLIC)
    return _CONNECTIONS[parts.scheme](parts.hostname, port, timeout=_SILENCE)


def _next(address: str, location: str | None) -> str:
    if not location:
        raise _Refused("it leads nowhere")
    # Python reads headers as Latin-1; what isn't ASCII there goes on percent-encoded.
    written = quote(location.strip().encode("latin-1"), safe="%/:=&?~#+!$,;'@()*[]")
    try:
        return urljoin(address, written)
    except ValueError:
        raise _Refused(_NOT_PUBLIC) from None


def _all(site: http.client.HTTPResponse, max_bytes: int) -> bytes:
    found = site.read(max_bytes + 1)
    if len(found) > max_bytes:
        raise _Refused("it is too large")
    if site.length:  # Python says nothing of an answer cut off here.
        raise http.client.IncompleteRead(found, site.length)
    return found


def main(allowed: Collection[tuple[str, int]] = ()) -> None:
    """`allowed` is only for the tests, as the guard's."""
    guarded.install(allowed)
    guarded.limit_memory()
    ask = json.loads(Path("ask.json").read_text())
    said = fetch(ask["address"], ask["headers"], ask["max_bytes"], Path("body"))
    json.dump(said, sys.stdout)


if __name__ == "__main__":
    main()
