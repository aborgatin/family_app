#!/usr/bin/env bash
# Self-test for scripts/check-doc-width.sh. Writes throwaway docs to a temp directory, so it never
# touches this checkout. Run from anywhere:
#
#   scripts/check-doc-width-test.sh
set -euo pipefail

guard="$(cd "$(dirname "$0")" && pwd)/check-doc-width.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failures=0

# expect <pass|fail> <name> <doc body>
expect() {
  local want="$1" name="$2" file="$tmp/$2.md"
  printf '%s\n' "$3" >"$file"
  if "$guard" "$file" 2>/dev/null; then got=pass; else got=fail; fi
  if [[ "$got" == "$want" ]]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $want, got $got"
    failures=$((failures + 1))
  fi
}

words() { # words <n>: n words of «Слово» (Cyrillic counts as one character each)
  local i out=""
  for ((i = 0; i < $1; i++)); do out+="Слово "; done
  printf '%s' "${out% }"
}
x100="$(printf 'x%.0s' {1..100})"

expect pass short "# Doc"$'\n\n'"$(words 16)"$'\n'"- $(words 16)"
expect fail long-prose "# Doc"$'\n\n'"$(words 17)"
expect fail long-list-item "- $(words 17)"
expect fail long-quote "> $(words 17)"
expect pass table "| $(words 30) |"
expect pass heading "## $(words 30)"
expect fail issue-number-is-no-heading "#288; $(words 17)"
expect pass fenced $'```\n'"$(words 30)"$'\n```'
expect pass long-url "- https://example.com/$x100 and more"
expect fail url-after-words "$(words 3) https://example.com/$x100"

# expect_fix <name> <doc body> <fixed body>: --fix writes the fixed body.
expect_fix() {
  local name="fix-$1" file="$tmp/fix-$1.md"
  printf '%s\n' "$2" >"$file"
  "$guard" --fix "$file" >/dev/null 2>&1 || true
  if [[ "$(cat "$file")" == "$3" ]]; then
    echo "ok   $name"
  else
    echo "FAIL $name: got"
    cat "$file"
    failures=$((failures + 1))
  fi
}

expect_fix leaves-short-lines $'Short\nlines  \nstay.' $'Short\nlines  \nstay.'
expect_fix pushes-into-the-next-line "$(words 17)"$'\nnext\nlast' "$(words 16)"$'\nСлово next\nlast'
expect_fix indents-a-list-item "  - $(words 17)"$'\n  - next' "  - $(words 16)"$'\n    Слово\n  - next'
expect_fix keeps-a-quote "> $(words 17)"$'\n> next' "> $(words 16)"$'\n> Слово next'
expect_fix stops-at-a-blank-line "$(words 17)"$'\n\nnext' "$(words 16)"$'\nСлово\n\nnext'
expect_fix stops-at-a-fence "$(words 17)"$'\n```\ncode\n```' "$(words 16)"$'\nСлово\n```\ncode\n```'
expect_fix keeps-a-hard-break "$(words 17)  "$'\nnext' "$(words 16)"$'\nСлово  \nnext'
expect_fix starts-no-line-with-a-marker "$(words 16) word - x" "$(words 16)"$'\nword - x'
expect_fix wraps-a-line-that-starts-with-an-issue-number "#288; $(words 16)" "#288; $(words 15)"$'\nСлово'
expect_fix leaves-tables-and-fences "| $(words 30) |"$'\n\n```\n'"$(words 30)"$'\n```' "| $(words 30) |"$'\n\n```\n'"$(words 30)"$'\n```'

if [[ $failures -gt 0 ]]; then
  echo "check-doc-width-test: $failures case(s) failed" >&2
  exit 1
fi
