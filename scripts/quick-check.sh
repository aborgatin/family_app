#!/usr/bin/env bash
# The fast checks, for between TDD cycles (about 20 s once Gradle's daemon is warm), from any
# directory:
#
#   scripts/quick-check.sh        # guards, format check, lint, typecheck, compile with Error Prone
#   scripts/quick-check.sh --fix  # formats first (Prettier, spotlessApply, wraps docs), then checks
#
# Runs the guards that take no time (docs' width and index, error codes, CI filters, shell,
# screenshots; under a second in all, without their self-tests), web `format:check`, `lint`,
# `typecheck` and backend `spotlessCheck compileJava compileTestJava` (Error Prone, -Werror), the
# backend in parallel with the web. No tests, no Docker: scripts/check.sh runs everything before a
# push. Prints each failed part's
# output and ends with a line per part.
set -euo pipefail

fix=false
case "${1:-}" in
  "") ;;
  --fix) fix=true ;;
  *)
    echo "usage: $0 [--fix]" >&2
    exit 2
    ;;
esac
(($# <= 1)) || {
  echo "usage: $0 [--fix]" >&2
  exit 2
}

root="$(cd "$(dirname "$0")/.." && pwd)"
source "$root/scripts/lib/toolchain.sh"
use_node22 || { echo "quick-check.sh: Node 22+ not found (brew install node@22)." >&2; exit 1; }
use_jdk21 || { echo "quick-check.sh: JDK 21 not found: set JAVA_HOME or brew install openjdk@21." >&2; exit 1; }
[[ -n "${JAVA_HOME:-}" ]] && PATH="$JAVA_HOME/bin:$PATH"

out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT

backend_tasks=(spotlessCheck compileJava compileTestJava)
$fix && backend_tasks=(spotlessApply "${backend_tasks[@]}")
(cd "$root/backend" && ./gradlew -q "${backend_tasks[@]}") >"$out/backend" 2>&1 &
backend_pid=$!

if modules_stale "$root/web"; then
  (cd "$root/web" && npm ci >&2)
fi
results=()
failed=false
for guard in check-doc-index check-error-codes check-ci-filters check-shell check-screens; do
  if "$root/scripts/$guard.sh" >"$out/$guard" 2>&1; then
    results+=("passed  $guard.sh")
  else
    results+=("failed  $guard.sh")
    echo "=== $guard.sh" && cat "$out/$guard"
    failed=true
  fi
done
web_part() { # web_part <npm script> [hint]
  if (cd "$root/web" && npm run --silent "$1") >"$out/$1" 2>&1; then
    results+=("passed  web: $1")
  else
    results+=("failed  web: $1${2:+ ($2)}")
    echo "=== web: $1" && cat "$out/$1"
    failed=true
  fi
}
$fix && (cd "$root/web" && npm run --silent format >/dev/null)
web_part format:check "format with: scripts/quick-check.sh --fix"
web_part lint
web_part typecheck

doc_width=("$root/scripts/check-doc-width.sh")
$fix && doc_width+=(--fix)
if "${doc_width[@]}" >"$out/docs" 2>&1; then
  results+=("passed  docs: width")
else
  results+=("failed  docs: width (wrap with: scripts/quick-check.sh --fix)")
  echo "=== docs: width" && cat "$out/docs"
  failed=true
fi

if wait "$backend_pid"; then
  results+=("passed  backend: ${backend_tasks[*]}")
else
  results+=("failed  backend: ${backend_tasks[*]} (unformatted Java: scripts/quick-check.sh --fix)")
  echo "=== backend: ${backend_tasks[*]}" && cat "$out/backend"
  failed=true
fi

printf '  %s\n' "${results[@]}"
if $failed; then
  echo "quick-check.sh: FAILED" >&2
  exit 1
fi
echo "quick-check.sh: passed"
