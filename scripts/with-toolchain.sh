#!/usr/bin/env bash
# Runs one command with JDK 21 and Node 22+ on hand, found as scripts/check.sh finds them
# (scripts/lib/toolchain.sh). The command runs in the current directory, with its arguments and
# exit status unchanged; no `source` or exported PATH needed:
#
#   scripts/with-toolchain.sh ./gradlew test --tests '*ItemSyncTest'   # from backend/
#   scripts/with-toolchain.sh npx vitest run src/features/lists        # from web/
#   ../scripts/with-toolchain.sh npm run typecheck
#
# Fails before running the command, naming the missing tool, when either is not installed. Run from
# inside web/, it first installs web/node_modules with `npm ci` when they are missing or older than
# package-lock.json (as check.sh does), so a fresh worktree's first vitest run works.
# Self-test: scripts/with-toolchain-test.sh
set -euo pipefail

(($# >= 1)) || {
  echo "usage: $0 <command> [args...]" >&2
  exit 2
}

scripts="$(cd "$(dirname "$0")" && pwd)"
source "$scripts/lib/toolchain.sh"
use_node22 || {
  echo "with-toolchain.sh: Node 22+ not found on PATH or in /opt/homebrew/opt/node@22/bin (brew install node@22)." >&2
  exit 1
}
use_jdk21 || {
  if [[ -n "${JAVA_HOME:-}" ]]; then
    found="$(java_major "$JAVA_HOME/bin/java")"
    echo "with-toolchain.sh: JDK 21 needed, but JAVA_HOME=$JAVA_HOME is ${found:+JDK }${found:-no JDK}: point JAVA_HOME at JDK 21 or unset it." >&2
  else
    echo "with-toolchain.sh: JDK 21 not found: set JAVA_HOME or brew install openjdk@21." >&2
  fi
  exit 1
}
[[ -n "${JAVA_HOME:-}" ]] && PATH="$JAVA_HOME/bin:$PATH"

web="$(cd "$scripts/../web" 2>/dev/null && pwd -P || true)"
if [[ -n "$web" && "$(pwd -P)/" == "$web/"* ]] &&
  [[ ! -f "$web/node_modules/.package-lock.json" || "$web/package-lock.json" -nt "$web/node_modules/.package-lock.json" ]]; then
  echo "with-toolchain.sh: web/node_modules missing or older than package-lock.json: npm ci" >&2
  (cd "$web" && npm ci >&2)
fi

exec "$@"
