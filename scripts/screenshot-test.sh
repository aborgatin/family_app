#!/usr/bin/env bash
# Self-test for scripts/screenshot.sh's parts that need no browser, Docker or build: the dates of
# `--date` and a route's `date` (scripts/screenshot/dates.mjs), the `--gallery` page (gallery.mjs),
# the routes `--changed` picks (changed.mjs) and more. The cases are in scripts/screenshot/screenshot.test.mjs. Needs Node 18+; runs in CI
# (job `migrations`) and in scripts/check.sh, from anywhere:
#
#   scripts/screenshot-test.sh
set -euo pipefail

dir="$(cd "$(dirname "$0")/screenshot" && pwd)"
exec node --test --test-reporter=dot "$dir/screenshot.test.mjs"
