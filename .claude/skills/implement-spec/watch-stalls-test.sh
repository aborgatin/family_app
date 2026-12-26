#!/usr/bin/env bash
# Self-test of watch-stalls.py. Writes transcripts of its own to a temp directory. Prints one `ok`
# line per case; exits 1 on a failure.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
source "$here/../../../scripts/lib/within.sh"
tmp="$(mktemp -d)"
watcher=""
trap '[[ -z "$watcher" ]] || kill "$watcher" 2>/dev/null || true; rm -rf "$tmp"' EXIT
export CLAUDE_CONFIG_DIR="$tmp" CLAUDE_CODE_SESSION_ID=mine STALL_POLL=0.1
failed=0

result() { # <name> <exit code of the case>
  if [[ "$2" == 0 ]]; then echo "ok $1"; else echo "FAIL $1; it printed:" && sed 's/^/  | /' "$tmp/out" && failed=1; fi
}

new_case() {
  rm -rf "$tmp/projects"
  mkdir -p "$tmp/projects/-repo/mine/subagents" "$tmp/projects/-repo/other/subagents"
}
at() { jq -nr --argjson ago "$1" 'now - $ago * 60 | strftime("%Y-%m-%dT%H:%M:%S.000Z")'; } # <minutes ago>
line() { # <session> <agent> <minutes ago> <role> <content JSON>
  jq -nc --arg at "$(at "$3")" --arg role "$4" --argjson content "$5" \
    '{type: $role, timestamp: $at, message: {role: $role, content: $content}}' \
    >>"$tmp/projects/-repo/$1/subagents/agent-$2.jsonl"
}
call() { # <session> <agent> <minutes ago> <call id> <command>
  line "$1" "$2" "$3" assistant "$(jq -nc --arg id "$4" --arg c "$5" '[{type: "tool_use", id: $id, name: "Bash", input: {command: $c}}]')"
}
answer() { # <session> <agent> <minutes ago> <call id>
  line "$1" "$2" "$3" user "$(jq -nc --arg id "$4" '[{type: "tool_result", tool_use_id: $id, content: "done"}]')"
}
watch() {
  "$here/watch-stalls.py" "$@" >"$tmp/out" 2>&1 &
  watcher=$!
}
ended() { ! kill -0 "$watcher" 2>/dev/null; }
finds() { # <name> <pattern...>: the watcher ends by itself with exit 0 and says each
  local name="$1" status=0 pattern
  shift
  within 5 ended || status=1
  ((status)) || wait "$watcher" || status=1
  for pattern in "$@"; do grep -q -- "$pattern" "$tmp/out" || status=1; done
  kill "$watcher" 2>/dev/null || true
  watcher=""
  result "$name" "$status"
}
goes_on() { # <name>: a second of ten polls later it still watches
  local status=0
  within 1 ended && status=1
  kill "$watcher" 2>/dev/null || true
  wait "$watcher" 2>/dev/null || true
  watcher=""
  result "$1" "$status"
}

new_case
echo '{"description": "Ticket #12"}' >"$tmp/projects/-repo/mine/subagents/agent-a1.meta.json"
call mine a1 9 c1 "ls"
answer mine a1 8 c1
call mine a1 7 c2 $'python3 - <<X\nedit\nX'
watch
finds "a call without a result for 7 minutes, with its agent and command" "a1" "Ticket #12" "Bash" "7 min" "python3 - <<X edit X"

new_case
call mine a1 5 c1 "gradlew test"
watch
goes_on "a call of 5 minutes is left alone"

new_case
call mine a1 5 c1 "gradlew test"
watch 4
finds "the limit can be given" "gradlew test"

new_case
call mine a1 30 c1 "long, but it ended"
answer mine a1 10 c1
watch
goes_on "a call with a result is no stall, however long it took"

new_case
call mine a1 30 c1 "one of two"
call mine a1 30 c2 "the other"
answer mine a1 29 c1
watch
finds "one of two calls made together" "the other"

# A transcript also holds copies of what was sent to the API, without a time.
new_case
call mine a1 30 c1 "answered, then copied"
answer mine a1 29 c1
echo '{"type": "api-request-blob", "message": {"role": "assistant", "content": [{"type": "tool_use", "id": "c1", "name": "Bash", "input": {"command": "ls"}}]}}' \
  >>"$tmp/projects/-repo/mine/subagents/agent-a1.jsonl"
watch
goes_on "a copy of an answered call is no call"

new_case
call other a1 30 c1 "not ours"
watch
goes_on "another session's agents are left alone"

new_case
rm -rf "$tmp/projects/-repo/mine"
watch
sleep 0.3
mkdir -p "$tmp/projects/-repo/mine/subagents"
printf '{"type": "assis' >"$tmp/projects/-repo/mine/subagents/agent-a0.jsonl" # a line half written
call mine a2 8 c1 "started later"
finds "an agent started after the watcher" "a2" "started later"

exit "$failed"
