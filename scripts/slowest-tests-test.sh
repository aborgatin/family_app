#!/usr/bin/env bash
# Self-test for scripts/slowest-tests.sh, on made-up reports in a temp directory. Run from anywhere:
#
#   scripts/slowest-tests-test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")" && pwd)/slowest-tests.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
unset GITHUB_STEP_SUMMARY
failures=0

# expect <name> <wanted> <got>
expect() {
  if [[ "$3" == "$2" ]]; then
    echo "ok   $1"
  else
    printf 'FAIL %s: expected\n%s\ngot\n%s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}

mkdir "$tmp/reports" "$tmp/empty"
cat >"$tmp/reports/TEST-app.OneTest.xml" <<'XML'
<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="app.OneTest" tests="2" skipped="0" failures="1" errors="0" timestamp="2026-01-01T00:00:00.000Z" hostname="mac" time="10.5">
  <properties/>
  <testcase name="quick()" classname="app.OneTest" time="0.4"/>
  <testcase name="[1] a=&quot;x&quot;, b=&lt;p&gt; &amp; c" classname="app.OneTest" time="9.96">
    <failure message="no" type="E">no</failure>
  </testcase>
  <system-out><![CDATA[
<testcase name="printed()" classname="app.OneTest" time="99"/>
]]></system-out>
</testsuite>
XML
cat >"$tmp/reports/TEST-app.sub.TwoTest\$Inner.xml" <<'XML'
<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="app.sub.TwoTest$Inner" tests="1" skipped="0" failures="0" errors="0" timestamp="2026-01-01T00:00:00.000Z" hostname="mac" time="2.25">
  <properties/>
  <testcase name="middling()" classname="app.sub.TwoTest$Inner" time="2.0"/>
</testsuite>
XML

wanted='Slowest tests (s):
    10.0  OneTest > [1] a="x", b=<p> & c
     2.0  TwoTest$Inner > middling()

Slowest test classes (s):
    10.5  OneTest
     2.2  TwoTest$Inner'
expect "the slowest first, as many as asked for" "$wanted" "$("$script" "$tmp/reports" 2)"

GITHUB_STEP_SUMMARY="$tmp/summary" "$script" "$tmp/reports" 2 >/dev/null
expect "the same on the summary page in CI" "$(printf '```\n%s\n```' "$wanted")" "$(cat "$tmp/summary")"

if "$script" "$tmp/empty" >/dev/null 2>&1; then got=passes; else got=fails; fi
expect "a folder without reports" fails "$got"

((failures == 0)) || exit 1
echo "slowest-tests-test: all passed"
