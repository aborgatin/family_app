#!/usr/bin/env bash
# Doc width guard: prose lines in docs/ are at most 100 characters, as Prettier wraps the web's
# Markdown and google-java-format the Java, so a diff of a doc shows the sentence that changed, not
# a whole paragraph. Fails on a longer line, unless it can't be wrapped: a table row, a heading, an
# HTML line, a link reference, a line in a code fence, or one whose first space after its indent
# comes after column 100 (a long URL). Files in ALLOWED below are skipped. Runs in CI (job
# `migrations`) and in scripts/check.sh, from anywhere:
#
#   scripts/check-doc-width.sh            # every docs/**/*.md
#   scripts/check-doc-width.sh <file>...  # just these files (the self-test uses this)
#
# Self-test: scripts/check-doc-width-test.sh
set -euo pipefail

# Files not checked yet, as glob patterns from the repo root, each with the reason.
ALLOWED=(
  'docs/architecture/backend*.md' # being split by #200's docs work in parallel: wrap after it lands
  'docs/architecture/deployment.md' # being edited by #200's docs work in parallel: same
  'docs/agents/*.md' # being edited by #200's brief work in parallel: same
)

if [[ $# -gt 0 ]]; then
  files=("$@")
else
  cd "$(cd "$(dirname "$0")/.." && pwd)"
  files=()
  while IFS= read -r f; do
    for pattern in "${ALLOWED[@]}"; do
      # shellcheck disable=SC2053 # the pattern is a glob on purpose
      [[ "$f" == $pattern ]] && continue 2
    done
    files+=("$f")
  done < <(find docs -name '*.md' | sort)
fi

found=0
for f in "${files[@]}"; do
  problems="$(perl -CSD -ne '
    if (/^\s*(```|~~~)/) { $fence = !$fence; next }
    next if $fence;
    chomp;
    next if length($_) <= 100 || /^\s*(\||#|<|\[[^\]]+\]:)/;
    my ($prefix) = /^((?:\s*>\s?)*\s*(?:(?:[-*+]|\d+[.)])\s+)?)/;
    next if index(substr($_, length $prefix), " ") < 0
      || index(substr($_, length $prefix), " ") + length($prefix) >= 100;
    print "$.: ", length($_), " characters\n";
  ' "$f")"
  if [[ -n "$problems" ]]; then
    sed "s|^|$f:|" <<<"$problems" >&2
    found=1
  fi
done

if [[ $found -eq 1 ]]; then
  echo "check-doc-width: wrap these lines at 100 characters (a list item's next lines indented to its text)" >&2
  exit 1
fi
