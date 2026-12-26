#!/usr/bin/env bash
# Self-test of .claude/hooks/no-waiting-subagent.sh. Prints one `ok` line per case; exits 1 on a
# failure.
set -euo pipefail

hook="$(cd "$(dirname "$0")" && pwd)/no-waiting-subagent.sh"
failed=0

check() { # <name> <expected jq condition on the answer, or empty for no answer> <input JSON>
  local out status=0
  out="$("$hook" <<<"$3")" || status=$?
  if ((status == 0)) && { [[ -z "$2" && -z "$out" ]] || { [[ -n "$2" ]] && jq -e "$2" <<<"$out" >/dev/null; }; }; then
    echo "ok $1"
  else
    echo "FAIL $1: exit $status, got '$out'"
    failed=1
  fi
}

prompt='"hook_event_name": "PermissionRequest", "tool_name": "Bash", "tool_input": {"command": "rm -rf $X/"}'
denied='.hookSpecificOutput | .hookEventName == "PermissionRequest" and .decision.behavior == "deny"'
check "a subagent's prompt is denied" "$denied" "{$prompt, \"agent_id\": \"a1b2\", \"agent_type\": \"general-purpose\"}"
check "with what to do instead" '.hookSpecificOutput.decision.message | test("Write or Edit") and test("one job") and test("literal path")' \
  "{$prompt, \"agent_id\": \"a1b2\"}"
check "the main session's prompt reaches the human" "" "{$prompt}"
check "also in a session started as an agent" "" "{$prompt, \"agent_type\": \"reviewer\"}"
check "an empty agent id is the main session" "" "{$prompt, \"agent_id\": \"\"}"

exit "$failed"
