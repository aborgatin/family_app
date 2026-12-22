#!/usr/bin/env bash
# CI filter guard: a pull request runs the backend or web job only when a file in that job's path
# filter changed (`changes` in .github/workflows/ci.yml), so a file a job reads from the other
# folder must be in its filter; else a PR that changes only that file skips the tests that read it
# (the #114 retro). Finds those files as quoted relative paths, "../web/…" in backend/build.gradle.kts
# and backend/src, '../../backend/…' in web/src, and fails for each one no pattern covers. Runs in CI
# (job `migrations`) and in scripts/check.sh, from anywhere:
#
#   scripts/check-ci-filters.sh         # this checkout
#   scripts/check-ci-filters.sh <root>  # another one (the self-test uses this)
#
# Self-test: scripts/check-ci-filters-test.sh
set -euo pipefail

cd "${1:-"$(dirname "$0")/.."}"

# filter <name>: the filter's path patterns, one per line, without its `*alias` entries.
filter() {
  awk -v name="$1" '
    /^ *filters: \|/ { match($0, /^ */); depth = RLENGTH; inside = 1; next }
    !inside || /^ *(#|$)/ { next }
    { match($0, /^ */); if (RLENGTH <= depth) { inside = 0; next } }
    /^ *[a-z_-]+:/ { key = $1; sub(/:$/, "", key); next }
    key == name && $1 == "-" && $2 !~ /^\*/ { print $2 }
  ' .github/workflows/ci.yml
}

# read_from <folder> <path>...: the files and folders under <folder>/ the sources at <path>s name.
read_from() {
  local folder="$1"
  shift
  { grep -rhoE "[\"'\`](\.\./)+$folder/[^\"'\`]+" "$@" || true; } | sed -E 's|^.(\.\./)+||' | sort -u
}

found=0
# check <filter> <folder> <path>...: every file read from <folder>/ is covered by the filter.
check() {
  local name="$1" folder="$2" patterns file probe pattern
  shift 2
  patterns="$(filter "$name")"
  if [[ -z "$patterns" ]]; then
    echo "check-ci-filters: no \`$name\` filter found in .github/workflows/ci.yml" >&2
    found=1
    return
  fi
  while IFS= read -r file; do
    [[ -n "$file" ]] || continue
    probe="$file"
    [[ -d "$file" ]] && probe="$file/any"
    while IFS= read -r pattern; do
      # shellcheck disable=SC2053 # the pattern is a glob on purpose
      [[ "$probe" == $pattern ]] && continue 2
    done <<<"$patterns"
    echo "$file: read by $name, but not in the \`$name\` filter of .github/workflows/ci.yml" >&2
    found=1
  done <<<"$(read_from "$folder" "$@")"
}

check backend web backend/build.gradle.kts backend/src
check web backend web/src

if [[ $found -eq 1 ]]; then
  echo "check-ci-filters: add each path to that filter (a folder as \`<folder>/**\`)" >&2
  exit 1
fi
