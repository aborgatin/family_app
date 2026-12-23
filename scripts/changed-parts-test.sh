#!/usr/bin/env bash
# Self-test for scripts/lib/changed-parts.sh, what `check.sh --changed` runs. Uses this checkout's
# ci.yml for the real filters and throwaway repos in a temp directory. Run from anywhere:
#
#   scripts/changed-parts-test.sh
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
source "$root/scripts/lib/changed-parts.sh"
ci="$root/.github/workflows/ci.yml"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failures=0

expect() { # expect <name> <want> <got>
  if [[ "$2" == "$3" ]]; then
    echo "ok   $1"
  else
    echo "FAIL $1: expected '$2', got '$3'"
    failures=$((failures + 1))
  fi
}

parts() { # parts <ci.yml> <files, one per line>: the parts that run, as "backend web update_flow downloader"
  local part out=""
  for part in backend web update_flow downloader; do
    if part_changed "$1" "$part" "$2"; then out+="${out:+ }$part"; fi
  done
  echo "$out"
}

expect "a guard script needs neither" "" "$(parts "$ci" $'scripts/check-error-codes.sh\ndocs/design.md')"
expect "a backend file" "backend" "$(parts "$ci" backend/src/main/java/app/A.java)"
expect "a web file" "web" "$(parts "$ci" web/src/features/lists/ListPage.tsx)"
expect "a file of the update flow" "web update_flow" "$(parts "$ci" web/src/shared/pwa/appUpdates.ts)"
expect "the update flow's own script" "update_flow" "$(parts "$ci" scripts/update-flow/flow.mjs)"
expect "a file of the downloader" "downloader" "$(parts "$ci" downloader/family_downloader/jobs.py)"
expect "a web file the backend build reads" "backend web" "$(parts "$ci" web/src/shared/api/errorMessages.ts)"
expect "the error texts, which the backend build reads" "backend web" \
  "$(parts "$ci" web/src/shared/i18n/locales/ru.errors.json)"
expect "the screens' texts" "web" "$(parts "$ci" web/src/shared/i18n/locales/ru.json)"
expect "a backend file the web tests read" "backend web" "$(parts "$ci" backend/src/main/resources/announcements.json)"
expect "one relevant file among others" "web" "$(parts "$ci" $'docs/design.md\nweb/package.json\nCLAUDE.md')"
expect "ci.yml itself (the *workflow alias)" "backend web update_flow downloader" "$(parts "$ci" .github/workflows/ci.yml)"
expect "a folder that only starts alike" "" "$(parts "$ci" website/index.html)"
expect "nothing changed" "" "$(parts "$ci" "")"

echo "jobs: {}" >"$tmp/no-filters.yml"
expect "no filters found: everything runs" "backend web update_flow downloader" "$(parts "$tmp/no-filters.yml" docs/design.md)"

repo="$tmp/repo"
git init -q -b main "$repo"
git() { command git -C "$repo" -c user.name=t -c user.email=t@example.com -c commit.gpgsign=false "$@"; }
touch "$repo/kept" "$repo/moved" "$repo/edited"
git add . && git commit -qm base
git update-ref refs/remotes/origin/main HEAD
git switch -qc work
git mv moved renamed && git commit -qm move
echo x >"$repo/edited"
touch "$repo/new file"
expect "committed (both names of a move), uncommitted and untracked files" \
  "edited moved new file renamed" "$(changed_files "$repo" | tr '\n' ' ' | sed 's/ $//')"
git update-ref -d refs/remotes/origin/main
if changed_files "$repo" >/dev/null 2>&1; then got=listed; else got=refused; fi
expect "no origin/main to compare with" "refused" "$got"

if ((failures > 0)); then
  echo "changed-parts-test: $failures case(s) failed" >&2
  exit 1
fi
echo "changed-parts-test: all cases passed"
