# The downloader's image (spec #235, ticket #268): Python, ffmpeg and yt-dlp. Repeatable: the base by
# digest, yt-dlp by hash; ffmpeg is the one of that Debian release.
#
#   docker build -t family-downloader downloader                  # the image
#   scripts/downloader-test.sh                                    # its tests, without a network
FROM python:3.13-slim-trixie@sha256:8ecf205d1da0963036b80808e1d91b2a92c6eb305ecf9e663b5b4934e33d0f1f AS program
# A new value installs ffmpeg anew, with Debian's security updates: `publish` caches the layers and
# passes the week.
ARG FFMPEG_AS_OF=
RUN apt-get update \
  && apt-get install -y --no-install-recommends ffmpeg \
  && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY requirements.txt ./
RUN pip install --no-cache-dir --no-deps --require-hashes -r requirements.txt
COPY family_downloader/ family_downloader/
# `docker compose exec downloader update` (deployment.md "The downloader").
RUN printf '#!/bin/sh\ncd /app && exec python -m family_downloader update\n' >/usr/local/bin/update \
  && chmod +x /usr/local/bin/update \
  && python -m compileall -q family_downloader \
  && useradd --system --uid 10001 --gid nogroup --no-create-home downloader \
  && install -d -o downloader -g nogroup -m 700 /data
ENV PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1 DOWNLOADER_DATA=/data
USER downloader
VOLUME /data

# The tests, run in the very image they test.
FROM program AS test
COPY tests/ tests/
CMD ["python", "-m", "unittest", "discover", "-s", "tests", "-t", "."]

FROM program
CMD ["python", "-m", "family_downloader"]
