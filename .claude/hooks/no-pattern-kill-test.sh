#!/usr/bin/env bash
# Self-test of .claude/hooks/no-pattern-kill.sh. Prints one `ok` line per case; exits 1 on a failure.
set -euo pipefail

hook="$(cd "$(dirname "$0")" && pwd)/no-pattern-kill.sh"
failed=0

check() { # <expected exit> <command>
  local got=0
  jq -n --arg c "$2" '{tool_name: "Bash", tool_input: {command: $c}}' | "$hook" 2>/dev/null || got=$?
  if [[ "$got" == "$1" ]]; then echo "ok $1: $2"; else echo "FAIL want $1 got $got: $2"; failed=1; fi
}

check 2 "pkill -f 'gradlew.*test'"
check 2 "cd /x && pkill -f vite 2>/dev/null; scripts/check.sh"
check 2 "killall java"
check 2 "sudo pkill node"
check 0 "kill 12345"
check 0 "kill -TERM \$pid"
check 0 "grep -rn pkill docs/"
check 0 "echo done"
check 2 "ps aux | xargs pkill"
check 0 "echo 'use pkill carefully'"

exit "$failed"
