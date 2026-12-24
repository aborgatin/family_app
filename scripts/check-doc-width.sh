#!/usr/bin/env bash
# Doc width guard: prose lines in docs/ are at most 100 characters, as Prettier wraps the web's
# Markdown and google-java-format the Java, so a diff of a doc shows the sentence that changed, not
# a whole paragraph. Fails on a longer line, unless it can't be wrapped: a table row, a heading (`#`s
# and a space; a line that starts with an issue number, `#12`, is prose), an HTML line, a link
# reference, a line in a code fence, or one whose first space after its indent comes after column 100
# (a long URL). Files in ALLOWED below are skipped. Runs in CI (job `migrations`) and in
# scripts/check.sh, from anywhere:
#
#   scripts/check-doc-width.sh            # every docs/**/*.md
#   scripts/check-doc-width.sh <file>...  # just these files (the self-test uses this)
#   scripts/check-doc-width.sh --fix [<file>...]  # wraps the long lines first, then checks
#
# --fix moves the words past column 100 to the next line of the same paragraph and goes on only
# while that makes the next one too long, so the diff stays small. scripts/quick-check.sh --fix
# runs it.
#
# Self-test: scripts/check-doc-width-test.sh
set -euo pipefail

# Files not checked yet, as glob patterns from the repo root, each with the reason.
ALLOWED=()

# A line that can't be wrapped, for both Perl programs below: a table row, a heading, an HTML line,
# a link reference.
export UNWRAPPABLE='^\s*(\||#{1,6}(\s|$)|<|\[[^\]]+\]:)'

fix=false
if [[ "${1:-}" == --fix ]]; then
  fix=true
  shift
fi

if [[ $# -gt 0 ]]; then
  files=("$@")
else
  cd "$(cd "$(dirname "$0")/.." && pwd)"
  files=()
  while IFS= read -r f; do
    # ${…+…}: macOS's bash 3.2 calls an empty array unbound under `set -u`.
    for pattern in ${ALLOWED[@]+"${ALLOWED[@]}"}; do
      # shellcheck disable=SC2053 # the pattern is a glob on purpose
      [[ "$f" == $pattern ]] && continue 2
    done
    files+=("$f")
  done < <(find docs -name '*.md' | sort)
fi

wrap() { # wrap <file>
  perl -CSD -Mutf8 -e '
    my $file = shift;
    open(my $in, "<", $file) or die "$file: $!\n";
    my @lines = <$in>;
    close $in;
    chomp @lines;
    # What starts a block of its own, so it is not joined to the line above, nor made by a wrap.
    my $block = qr/(?:[-*+]|\d+[.)])(?:\s|$)|#{1,6}(?:\s|$)|[|<>]|```|~~~|\[[^\]]+\]:|[-=*_]+\s*$/;
    my ($fence, $changed);
    for (my $i = 0; $i < @lines; $i++) {
      my $line = $lines[$i];
      if ($line =~ /^\s*(```|~~~)/) { $fence = !$fence; next }
      next if $fence || length($line) <= 100 || $line =~ /$ENV{UNWRAPPABLE}/;
      my ($quote, $marker) = $line =~ /^((?:\s*>\s?)*\s*)((?:(?:[-*+]|\d+[.)])\s+)?)/;
      my $indent = $quote . " " x length $marker;
      my $break = 101;
      while (($break = rindex($line, " ", $break - 1)) >= length $indent) {
        last if substr($line, $break + 1) !~ /^\s*(?:$block|$)/;
      }
      next if $break < length $indent;    # nowhere to wrap: the check reports it
      my $rest = substr($line, $break + 1);
      ($lines[$i] = substr($line, 0, $break)) =~ s/\s+$//;
      $changed = 1;
      my $next = $lines[$i + 1] // "";
      my ($nextQuote, $text) = $next =~ /^((?:\s*>\s?)*\s*)(.*)$/;
      my $sameQuote = ($quote =~ tr/>//) == ($nextQuote =~ tr/>//);
      if ($text eq "" || !$sameQuote || $text =~ /^$block/ || $rest =~ /(?:  |\\)$/) {
        splice @lines, $i + 1, 0, "$indent$rest";
      } else {
        $lines[$i + 1] = "$nextQuote$rest $text";
      }
    }
    if ($changed) {
      open(my $out, ">", $file) or die "$file: $!\n";
      print $out "$_\n" for @lines;
    }
  ' "$1"
}

if $fix; then
  for f in "${files[@]}"; do wrap "$f"; done
fi

found=0
for f in "${files[@]}"; do
  problems="$(perl -CSD -ne '
    if (/^\s*(```|~~~)/) { $fence = !$fence; next }
    next if $fence;
    chomp;
    next if length($_) <= 100 || /$ENV{UNWRAPPABLE}/;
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
  echo "check-doc-width: wrap these lines at 100 characters (a list item's next lines indented to its text), or run scripts/check-doc-width.sh --fix" >&2
  exit 1
fi
