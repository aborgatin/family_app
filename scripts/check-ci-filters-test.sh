#!/usr/bin/env bash
# Self-test for scripts/check-ci-filters.sh. Builds throwaway checkouts in a temp directory, so it
# never touches this one. Run from anywhere:
#
#   scripts/check-ci-filters-test.sh
set -euo pipefail

guard="$(cd "$(dirname "$0")" && pwd)/check-ci-filters.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failures=0

# expect <pass|fail> <name> <backend filter entry> <Gradle line> <Java line> <web test line>
expect() {
  local want="$1" name="$2" got
  local root="$tmp/$name"
  mkdir -p "$root/.github/workflows" "$root/backend/src" "$root/web/src/cases"
  cat >"$root/.github/workflows/ci.yml" <<YML
      - with:
          filters: |
            workflow: &workflow
              - .github/workflows/ci.yml
            backend:
              - *workflow
              - backend/**
              # why
              - $3
            web:
              - *workflow
              - web/**
              - backend/src/shared.json
      - run: other
YML
  echo "$4" >"$root/backend/build.gradle.kts"
  echo "$5" >"$root/backend/src/ATest.java"
  echo "$6" >"$root/web/src/a.test.ts"
  if "$guard" "$root" 2>/dev/null; then got=pass; else got=fail; fi
  if [[ "$got" == "$want" ]]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $want, got $got"
    failures=$((failures + 1))
  fi
}

expect pass nothing-read 'web/src/a.ts' '' '' ''
expect pass gradle-file 'web/src/a.ts' 'from("../web/src/a.ts")' '' ''
expect fail gradle-file-missing 'web/src/a.ts' 'from("../web/src/b.ts")' '' ''
expect pass gradle-folder 'web/src/cases/**' 'from("../web/src/cases") { into("cases") }' '' ''
expect fail gradle-folder-missing 'web/src/a.ts' 'from("../web/src/cases")' '' ''
expect pass file-in-a-covered-folder 'web/src/cases/**' 'from("../web/src/cases/one.json")' '' ''
expect fail java-file-missing 'web/src/a.ts' '' 'Path.of("../web/eslint.config.js")' ''
expect pass web-file 'web/src/a.ts' '' '' "read('../../backend/src/shared.json')"
expect fail web-file-missing 'web/src/a.ts' '' '' "read('../../backend/src/Other.java')"

mkdir -p "$tmp/no-filters/.github/workflows" "$tmp/no-filters/backend/src" "$tmp/no-filters/web/src"
echo "jobs: {}" >"$tmp/no-filters/.github/workflows/ci.yml"
touch "$tmp/no-filters/backend/build.gradle.kts"
if "$guard" "$tmp/no-filters" 2>/dev/null; then
  echo "FAIL no-filters: expected fail, got pass"
  failures=$((failures + 1))
else
  echo "ok   no-filters"
fi

if ((failures > 0)); then
  echo "check-ci-filters-test: $failures case(s) failed" >&2
  exit 1
fi
echo "check-ci-filters-test: all cases passed"
