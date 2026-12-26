#!/usr/bin/env bash
# Lists the slowest backend tests and test classes of the last run, from Gradle's XML reports. Runs
# in CI after the tests (jobs `backend (…)`, also on the run's summary page), and by hand after
# `./gradlew test`, from anywhere:
#
#   scripts/slowest-tests.sh                # the 15 slowest of backend/build/test-results/test
#   scripts/slowest-tests.sh <folder> [n]   # the n slowest of another folder of reports
#
# A class's time includes its set-up and, for the first class that needs it, the start of the app.
# Self-test: scripts/slowest-tests-test.sh
set -euo pipefail
export LC_ALL=C # Names are cut at a byte, on every awk alike.

reports="${1:-"$(cd "$(dirname "$0")/.." && pwd)/backend/build/test-results/test"}"
most="${2:-15}"

shopt -s nullglob
files=("$reports"/TEST-*.xml)
((${#files[@]} > 0)) || {
  echo "slowest-tests: no test reports in $reports" >&2
  exit 1
}

# times <element> <attribute with the class>: "<seconds>\t<class>\t<test>" for each such element. What
# the tests printed comes after them all, and is not read.
times() {
  awk -v element="$1" -v class="$2" '
    function value(name,  at, rest) {
      at = index($0, " " name "=\"")
      if (!at) return ""
      rest = substr($0, at + length(name) + 3)
      return substr(rest, 1, index(rest, "\"") - 1)
    }
    FNR == 1 { printed = 0 }
    /^ *<system-out>/ { printed = 1 }
    !printed && $0 ~ "^ *<" element " " {
      name = value("name")
      gsub(/&quot;/, "\"", name); gsub(/&lt;/, "<", name); gsub(/&gt;/, ">", name)
      gsub(/&#10;/, " ", name); gsub(/&amp;/, "\\&", name)
      if (length(name) > 100) {
        name = substr(name, 1, 100)
        sub(/[^ -~]+$/, "", name) # Not half a letter.
        name = name "…"
      }
      short = value(class); sub(/.*\./, "", short)
      printf "%s\t%s\t%s\n", value("time"), short, name
    }
  ' "${files[@]}"
}

slowest() { sort -t $'\t' -k1,1 -rn | awk -F'\t' -v most="$most" "NR <= most { $1 }"; }

report() {
  echo "Slowest tests (s):"
  times testcase classname | slowest 'printf "%8.1f  %s > %s\n", $1, $2, $3'
  echo
  echo "Slowest test classes (s):"
  times testsuite name | slowest 'printf "%8.1f  %s\n", $1, $2'
}

text="$(report)"
echo "$text"
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
  printf '```\n%s\n```\n' "$text" >>"$GITHUB_STEP_SUMMARY"
fi
