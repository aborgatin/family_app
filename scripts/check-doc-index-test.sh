#!/usr/bin/env bash
# Self-test for scripts/check-doc-index.sh. Writes throwaway docs to a temp directory, so it never
# touches this checkout. Run from anywhere:
#
#   scripts/check-doc-index-test.sh
set -euo pipefail

guard="$(cd "$(dirname "$0")" && pwd)/check-doc-index.sh"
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

head=$'# Doc\n\nIntro.\n\n## Contents\n'
good_index=$'- [Stack](#stack): what it runs on\n- [Local store and sync](#local-store-and-sync): Dexie and the engine\n- [Home «Дети» and the Child page](#home-дети-and-the-child-page): the Children'
body=$'\n## Stack\n\nText.\n\n## Local store and sync\n\n### A subsection\n\n```md\n## Not a heading\n```\n\n## Home «Дети» and the Child page\n\nText.'

expect pass matches "$head$good_index$body"
expect fail no-index "# Doc$body"
expect fail missing-entry "$head"$'- [Stack](#stack): what it runs on\n- [Local store and sync](#local-store-and-sync): Dexie'"$body"
expect fail extra-entry "$head$good_index"$'\n- [Gone](#gone): a section since removed'"$body"
expect fail wrong-order "$head"$'- [Local store and sync](#local-store-and-sync): Dexie\n- [Stack](#stack): what it runs on\n- [Home «Дети» and the Child page](#home-дети-and-the-child-page): the Children'"$body"
expect fail no-summary "$head"$'- [Stack](#stack)\n- [Local store and sync](#local-store-and-sync): Dexie\n- [Home «Дети» and the Child page](#home-дети-and-the-child-page): the Children'"$body"
expect fail wrong-anchor "$head"$'- [Stack](#the-stack): what it runs on\n- [Local store and sync](#local-store-and-sync): Dexie\n- [Home «Дети» and the Child page](#home-дети-and-the-child-page): the Children'"$body"
old='## Stack'
expect fail renamed-heading "$head$good_index${body/"$old"/## Tech stack}"

# Sizes: a part (from a heading to the next one, down to `####`) holds at most 15 KB, and a section
# over that in all lists its subheadings, each a level deeper in the index.
text() { printf 'word %.0s' $(seq 1 "$(($1 * 1024 / 5))"); } # text <KB>
nine="$(text 9)"
sized=$'\n## Stack\n\n### Tools\n\n'"$nine"$'\n\n### `links`\n\n#### Reads\n\n'"$nine"$'\n\n#### Writes\n\n'"$nine"
stack='- [Stack](#stack): what it runs on'
tools='  - [Tools](#tools): the tools'
links='  - [`links`](#links): the Links'
reads='    - [Reads](#reads): what it reads'
writes='    - [Writes](#writes): what it writes'
sized_index() { printf '%s\n' "$@"; }

expect fail part-over-the-limit "$head$stack"$'\n\n## Stack\n\n'"$(text 16)"
expect pass part-under-the-limit "$head$stack"$'\n\n## Stack\n\n'"$(text 14)"
expect fail subheading-part-over-the-limit "$head$(sized_index "$stack" "$tools")"$'\n\n## Stack\n\n### Tools\n\n'"$(text 16)"
expect pass subheadings-listed "$head$(sized_index "$stack" "$tools" "$links" "$reads" "$writes")
$sized"
expect fail subheadings-of-a-large-section-missing "$head$stack
$sized"
expect fail one-subheading-missing "$head$(sized_index "$stack" "$tools" "$links" "$reads")
$sized"
expect fail subheadings-out-of-order "$head$(sized_index "$stack" "$links" "$reads" "$writes" "$tools")
$sized"
expect fail subheading-at-the-wrong-level "$head$(sized_index "$stack" "$tools" "$links" "$reads" "  ${writes#    }")
$sized"
expect fail subheading-without-summary "$head$(sized_index "$stack" "$tools" "$links" "$reads" '    - [Writes](#writes)')
$sized"
expect fail subheading-with-a-wrong-anchor "$head$(sized_index "$stack" "$tools" "$links" "$reads" '    - [Writes](#reads): what it writes')
$sized"
expect fail subentry-without-a-heading "$head$(sized_index "$stack" '  - [Gone](#gone): since removed')
$body"
twice=$'\n## Stack\n\n### Reads\n\nText.\n\n## Links\n\n### Reads\n\nText.'
expect pass same-subheading-twice "$head$(sized_index "$stack" '  - [Reads](#reads): of the Stack' '- [Links](#links): the Links' '  - [Reads](#reads-1): of the Links')
$twice"
expect fail same-subheading-twice-same-anchor "$head$(sized_index "$stack" '  - [Reads](#reads): of the Stack' '- [Links](#links): the Links' '  - [Reads](#reads): of the Links')
$twice"

# A section of many small parts may name them in its own entry instead: "one `###` per …: A, B".
parts=$'\n## Parts\n\n### Badge\n\n'"$nine"$'\n\n### Card and Tile\n\n'"$nine"
expect pass subheadings-named-in-the-entry "$head"$'- [Parts](#parts): one `###` per part: Badge,\n  Card and Tile\n'"$parts"
expect fail subheading-not-named-in-the-entry "$head"$'- [Parts](#parts): one `###` per part: Badge\n'"$parts"

if [[ $failures -gt 0 ]]; then
  echo "check-doc-index-test: $failures case(s) failed" >&2
  exit 1
fi
