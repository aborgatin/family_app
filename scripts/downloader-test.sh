#!/usr/bin/env bash
# Builds the downloader's image (downloader/, spec #235) and runs its tests in it, without a network:
# no test can call a real site. Used by CI's `downloader` job and scripts/check.sh. From anywhere:
#
#   scripts/downloader-test.sh                      # all tests
#   scripts/downloader-test.sh tests.test_formats   # some, as `python -m unittest` names them
#
# DOWNLOADER_IMAGE names the image it leaves behind (default family-downloader:test).
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
image="${DOWNLOADER_IMAGE:-family-downloader:test}"

docker build --quiet --target test -t "$image-tests" "$root/downloader" >/dev/null
docker build --quiet -t "$image" "$root/downloader" >/dev/null

run=(docker run --rm --init --network none --read-only --tmpfs /tmp --tmpfs /data:uid=10001
  --cap-drop ALL "$image-tests")
if (($# > 0)); then
  "${run[@]}" python -m unittest "$@"
else
  "${run[@]}"
fi
# Without its settings the program says what is missing and ends.
if said="$(docker run --rm --network none "$image" 2>&1)"; then
  echo "downloader-test: the image starts without a key: $said" >&2
  exit 1
fi
[[ "$said" == *"DOWNLOADER_KEY is not set"* ]] || {
  echo "downloader-test: the image says nothing of the missing key: $said" >&2
  exit 1
}
echo "downloader-test: passed"
