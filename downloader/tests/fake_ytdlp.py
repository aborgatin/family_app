"""The real yt-dlp with one more site, which is on this computer: `fake_ytdlp.py <port> <arguments…>`.

Everything else is as in production: the guard, its one exception the site's own port; the options;
yt-dlp's own downloading and ffmpeg. What an address of the site is, the test wrote (`fakes.Site`).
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

    import_extractors()
    extractors.value = {"FamilyFakeIE": FamilyFakeIE, **extractors.value}
    yt_dlp.main(sys.argv[2:])


if __name__ == "__main__":
    main()
