#!/usr/bin/env bash
# Runs one test file n times (default 10) to catch a flaky test, printing only the failed runs
# (their output), then each failed test with how many runs it failed in, the file that keeps the
# full output of the failed runs, and a pass count last. Exits 1 when any run failed. From any directory:
#
#   scripts/repeat-test.sh web/src/features/lists/categories.test.tsx
#   scripts/repeat-test.sh src/features/lists/categories.test.tsx 30     # from web/
#   scripts/repeat-test.sh backend/src/test/java/io/github/aborgatin/familyapp/lists/HideDoneSyncTest.java 5
#
# A web file (vitest) is found from the current directory or from web/; Node 22 is found as
# check.sh finds it (no JDK needed). A backend file (`*.java` under `src/test/java/`) runs as
# `./gradlew test --tests <class> --rerun` in backend/, with JDK 21; Docker for Testcontainers.
# A flaky test is fixed test-first: this script red (some runs fail), then green (n/n).
# REPEAT_TEST_DIR replaces web/ and REPEAT_TEST_GRADLE replaces backend/'s gradlew (the self-test
# uses both).
# Self-test: scripts/repeat-test-test.sh
set -euo pipefail

usage() {
  echo "usage: $0 <test file> [runs, default 10]" >&2
  exit 2
}
(($# >= 1 && $# <= 2)) || usage
runs="${2:-10}"
[[ "$runs" =~ ^[1-9][0-9]*$ ]] || usage

scripts="$(cd "$(dirname "$0")" && pwd)"
source "$scripts/lib/toolchain.sh"

failed_tests="$(mktemp)"
trap 'rm -f "$failed_tests"' EXIT
log=""
passed=0

# report_failure <run> <output>: prints a failed run, keeps it in $log and notes its failed tests.
report_failure() {
  # Outside the EXIT trap on purpose: it is there to be read afterwards.
  [[ -n "$log" ]] || log="$(mktemp "${TMPDIR:-/tmp}/repeat-test.XXXXXX")"
  { echo "=== run $1 of $runs failed"; echo "$2"; } | tee -a "$log"
  # vitest: ` FAIL  <file> > <name>`; Gradle: `<Class> > <method>() FAILED`. Once per run.
  sed -E $'s/\x1b\\[[0-9;]*m//g' <<<"$2" |
    sed -nE 's/^ *FAIL +(.*[^ ]) *$/\1/p; s/^(.+ > .+) FAILED$/\1/p' | sort -u >>"$failed_tests"
}

# finish <name>: the failed tests, the kept output and the pass count; the exit status.
finish() {
  if ((passed < runs)); then
    echo "=== failed tests (runs failed of $runs)"
    sort "$failed_tests" | uniq -c | sort -rn | sed -E 's/^ *([0-9]+) /  \1x  /'
    echo "full output: $log"
  fi
  echo "$1: $passed/$runs runs passed"
  ((passed == runs))
}

# A backend test class: `.../src/test/java/<package path>/<Class>.java`.
if [[ "$1" == *.java ]]; then
  [[ -f "$1" ]] || {
    echo "repeat-test.sh: $1 not found" >&2
    exit 2
  }
  path="$(cd "$(dirname "$1")" && pwd -P)/$(basename "$1")"
  [[ "$path" == */src/test/java/* ]] || {
    echo "repeat-test.sh: $1 is not under src/test/java/" >&2
    exit 2
  }
  class="${path##*/src/test/java/}"
  class="${class%.java}"
  class="${class//\//.}"
  gradle="${REPEAT_TEST_GRADLE:-}"
  if [[ -z "$gradle" ]]; then
    use_jdk21 || {
      echo "repeat-test.sh: JDK 21 not found (see scripts/lib/toolchain.sh)." >&2
      exit 1
    }
    gradle="$scripts/../backend/gradlew"
  fi
  for ((i = 1; i <= runs; i++)); do
    # --rerun: Gradle would otherwise skip a test task it considers up to date.
    if out="$(cd "$scripts/../backend" && "$gradle" test --tests "$class" --rerun 2>&1)"; then
      passed=$((passed + 1))
    else
      report_failure "$i" "$out"
    fi
  done
  finish "${class##*.}"
  exit
fi

dir="${REPEAT_TEST_DIR:-$scripts/../web}"
dir="$(cd "$dir" && pwd -P)"

if [[ -f "$1" ]]; then
  file="$(cd "$(dirname "$1")" && pwd -P)/$(basename "$1")"
elif [[ -f "$dir/$1" ]]; then
  file="$dir/$1"
else
  echo "repeat-test.sh: $1 not found (from here or from $dir)" >&2
  exit 2
fi
# vitest matches the path as written, so pass it relative to the project.
file="${file#"$dir/"}"

# Web: Node 22, no JDK.
use_node22 || {
  echo "repeat-test.sh: Node 22+ not found on PATH or in /opt/homebrew/opt/node@22/bin (brew install node@22)." >&2
  exit 1
}

cd "$dir"
for ((i = 1; i <= runs; i++)); do
  if out="$(node_modules/.bin/vitest run "$file" 2>&1)"; then
    passed=$((passed + 1))
  else
    report_failure "$i" "$out"
  fi
done

finish "$(basename "$file")"
