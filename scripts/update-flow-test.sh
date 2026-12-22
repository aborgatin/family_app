#!/usr/bin/env bash
# The update flow in a real browser (#259): an installed old version of the web app, a new one on the
# server, and an address only the new one has, as a push to a new screen opens it. Vitest fakes the
# service worker, and a broken update flow can keep its own fix from reaching the phones. From any
# directory:
#
#   scripts/update-flow-test.sh
#
# Builds the web app twice (the new version has one more route), serves both from a local server and
# runs the scenarios of scripts/update-flow/flow.mjs side by side: about half a minute. Runs in CI
# (job `update-flow`) and in scripts/check.sh; on a pull request, and with `check.sh --changed`, only
# when a file of the `update_flow` path filter of ci.yml changed. Needs Node 22+ and Google Chrome; no Docker, no backend. Uses the
# Playwright of scripts/screenshot.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
source "$root/scripts/lib/toolchain.sh"
use_node22 || { echo "update-flow-test.sh: Node 22+ not found (brew install node@22)." >&2; exit 1; }
has_chrome || { echo "update-flow-test.sh: Google Chrome not found." >&2; exit 1; }

for dir in web scripts/screenshot; do
  if modules_stale "$root/$dir"; then
    (cd "$root/$dir" && npm ci --silent)
  fi
done

out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
# Vite resolves the build from web/. Its output is long: shown only when it fails.
(cd "$root/web" && node "$root/scripts/update-flow/build.mjs" "$out") >"$out/build.log" 2>&1 || {
  cat "$out/build.log" >&2
  echo "update-flow-test.sh: the web build failed" >&2
  exit 1
}
node "$root/scripts/update-flow/flow.mjs" "$out"
