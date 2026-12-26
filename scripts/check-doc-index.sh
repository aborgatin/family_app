#!/usr/bin/env bash
# Doc index guard: each large doc agents read starts with a `## Contents` section, so an agent reads
# the index and then only the parts for its area (the M4 retro, #94). Fails when:
#   - the index and the `##` headings differ. An entry is `- [Heading](#anchor): one line on what it
#     covers`, in the headings' order;
#   - a part, from a heading (`##` to `####`) to the next one, is over 15 KB: split it under
#     subheadings (#351);
#   - a section over 15 KB in all doesn't list its subheadings, each as an entry indented by two more
#     spaces under its section's (a `###` over 15 KB in all lists its `####` the same way). A section
#     of many small parts may name them in its own entry instead: "one `###` per <what>: A, B, C".
#     Subheadings of a smaller section may be listed too; those listed are checked.
# Headings inside code fences don't count. Runs in CI (job `migrations`) and in scripts/check.sh,
# from anywhere:
#
#   scripts/check-doc-index.sh            # every docs/architecture/*.md and docs/design.md
#   scripts/check-doc-index.sh <file>...  # just these files (the self-test uses this)
#
# Self-test: scripts/check-doc-index-test.sh
set -euo pipefail

if [[ $# -gt 0 ]]; then
  files=("$@")
else
  cd "$(cd "$(dirname "$0")/.." && pwd)"
  files=(docs/architecture/*.md docs/design.md)
fi

found=0
for f in "${files[@]}"; do
  # Prints one line per problem; GitHub's anchor: lower case, punctuation dropped, spaces to `-`.
  problems="$(perl -CSD -Mutf8 -ne '
    # A heading and an index entry are both {level, name, path}; the path (names from the `##` down)
    # tells apart the same subheading in two sections.
    BEGIN { require bytes; $limit = 15 * 1024; @headings = (); @entries = (); %slugs = (); $fence = $in = $has = 0 }
    sub at { my ($trail, $level, $name) = @_; $#$trail = $level - 3; push @$trail, $name; join "\t", @$trail }
    sub kb { sprintf "%.1f KB", $_[0] / 1024 }

    $fence = !$fence if /^```/;
    if (!$fence && !/^```/ && /^(#{2,4}) (.+?)\s*$/) {
      my ($level, $name) = (length $1, $2);
      (my $slug = lc $name) =~ s/[^\p{L}\p{N}\s_-]//g;
      $slug =~ s/\s/-/g;
      my $n = $slugs{$slug}++;
      $slug .= "-$n" if $n;
      $in = $level == 2 && $name eq "Contents";
      if ($in) { $has = 1; next }
      push @headings, { level => $level, name => $name, slug => $slug, path => at(\@trail, $level, $name), part => 0 };
    }
    $headings[-1]{part} += bytes::length($_) if @headings && !$in;
    next if $fence || !$in;
    if (/^( {0,4})- /) {
      my $level = 2 + length($1) / 2;
      if (/^ *- \[(.+?)\]\(#([^)]+)\): \S/ && $level == int $level) {
        push @entries, { level => $level, name => $1, slug => $2, path => at(\@entry_trail, $level, $1), text => $_ };
      } else { chomp; print "index line without `- [Heading](#anchor): summary`: $_\n" }
    } elsif (/^ +\S/ && @entries) { $entries[-1]{text} .= $_ }

    END {
      print "no `## Contents` index\n" unless $has;
      my %entry = map { $_->{path} => $_ } @entries;
      my %heading = map { $_->{path} => $_ } @headings;
      for my $i (0 .. $#headings) {
        my $h = $headings[$i];
        $h->{all} = $h->{part};
        for my $below (@headings[$i + 1 .. $#headings]) {
          last if $below->{level} <= $h->{level};
          $h->{all} += $below->{part};
        }
      }
      my (@above, $last);
      for my $h (@headings) {
        my $title = "#" x $h->{level} . " $h->{name}";
        print "`$title` holds ", kb($h->{part}), " before the next heading, over ", kb($limit), ": split it under subheadings\n"
          if $h->{part} > $limit;
        $#above = $h->{level} - 3;
        my $parent = $above[-1];
        push @above, $h;
        my $e = $entry{$h->{path}};
        if ($e) {
          print "index entry `$h->{name}` links #$e->{slug}, the heading is #$h->{slug}\n" if $e->{slug} ne $h->{slug};
          next;
        }
        if ($parent) {
          next if $parent->{all} <= $limit;
          my $pe = $entry{$parent->{path}} or next; # reported once, for the parent
          (my $text = $pe->{text}) =~ s/\s+/ /g;
          next if $text =~ /one `###` per [^:]*: (.*?) ?$/ && grep { $_ eq $h->{name} } split /, /, $1;
        }
        print "heading `$title` is missing from the index\n";
      }
      my %position = map { $headings[$_]{path} => $_ } 0 .. $#headings;
      for my $e (@entries) {
        my $at = $position{$e->{path}};
        if (!defined $at) { print "index entry `$e->{name}` has no `", "#" x $e->{level}, "` heading in its section\n"; next }
        print "index entry `$e->{name}` is out of the headings\x27 order\n" if defined $last && $at <= $last;
        $last = $at;
      }
    }' "$f")"
  if [[ -n "$problems" ]]; then
    sed "s|^|$f: |" <<<"$problems" >&2
    found=1
  fi
done

if [[ $found -eq 1 ]]; then
  echo "check-doc-index: update the doc's \`## Contents\` index to match its headings, and split what is too large (see the header of scripts/check-doc-index.sh)" >&2
  exit 1
fi
