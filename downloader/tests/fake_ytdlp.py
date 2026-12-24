"""The real yt-dlp with one more site, which is on this computer: `fake_ytdlp.py <port> <arguments…>`.

Everything else is as in production: the guard, its one exception the site's own port; the options;
yt-dlp's own downloading and ffmpeg. What an address of the site is, the test wrote (`fakes.Site`).
yt-dlp's own sites are asked as ever, but `https://<host>/<path>` is answered by the same site, from
`Site.real`: no request leaves this computer. A timeout is 2 seconds, not 30.
"""

import sys

from family_downloader import guarded


def main() -> None:
    port = int(sys.argv[1])
    guarded.install(allowed={("127.0.0.1", port)})
    guarded.limit_memory()
    import yt_dlp
    from yt_dlp.extractor import import_extractors
    from yt_dlp.extractor.common import InfoExtractor
    from yt_dlp.globals import extractors
    from yt_dlp.networking.common import register_preference, register_rh
    from yt_dlp.networking._urllib import UrllibRH
    from yt_dlp.utils import ExtractorError

    class FamilyFakeIE(InfoExtractor):
        IE_NAME = "familyfake"
        _VALID_URL = rf"http://127\.0\.0\.1:{port}/watch/(?P<id>\w+)"

        def _real_extract(self, url):
            name = self._match_id(url)
            page = self._download_json(f"http://127.0.0.1:{port}/api/{name}", name)
            if "error" in page:
                raise ExtractorError(page["error"], expected=True)
            return page

    real = f"http://127.0.0.1:{port}/real/"

    @register_rh
    class FamilyFakeRH(UrllibRH):
        """Asks the site here in the place of the real one; errors are those of the real handler."""

        def _send(self, request):
            asked = request.copy()
            asked.url = asked.url.replace("https://", real, 1)
            response = super()._send(asked)
            response.url = response.url.replace(real, "https://", 1)
            return response

    register_preference(FamilyFakeRH)(lambda *_: 1000)

    import_extractors()
    extractors.value = {"FamilyFakeIE": FamilyFakeIE, **extractors.value}
    yt_dlp.main(
        ["--socket-timeout=2" if a.startswith("--socket-timeout") else a for a in sys.argv[2:]]
    )


if __name__ == "__main__":
    main()
