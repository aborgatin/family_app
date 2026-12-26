#!/usr/bin/env bash
# Claude Code PermissionRequest hook: denies a subagent's permission prompt at once, with what to do
# instead. A run works unattended for hours: two prompts nobody answered cost it 7 hours and 21
# minutes (the #305 retro, #351). The main session's prompts still reach the human. Wired in
# .claude/settings.json.
#
# Seen on 2026-12-26 with Claude Code 2.1.358, each on a real background subagent, whose call was
# refused at once with the message below:
#   - the event fires for a background subagent, and its input names it (`agent_id`, `agent_type`;
#     the main session's has no `agent_id`);
#   - in mode `default`, for a file written by a script in Bash;
#   - in mode `bypassPermissions` too, for the built-in safety check on removals. It was raised with a
#     command the check can't parse (a zsh-only expansion, removing nothing), not with a removal.
# A call that hangs without a prompt is not this hook's: implement-spec's watch-stalls.sh finds it.
#
# Reads the hook's JSON on stdin; prints the decision, or nothing to leave the prompt alone.
#
# Self-test: .claude/hooks/no-waiting-subagent-test.sh
set -euo pipefail

jq 'if (.agent_id // "") == "" then empty else {
  hookSpecificOutput: {
    hookEventName: "PermissionRequest",
    decision: {
      behavior: "deny",
      message: "Not approved: this repo refuses a subagent'"'"'s permission prompts at once, as nobody watches them (.claude/hooks/no-waiting-subagent.sh). The call was not run. The rules for your calls: change files with Write or Edit; give each Bash call one job, in plain syntax; remove only what you made yourself, by its literal path. If the call kept to them, or its removal was stopped, leave it undone and name it in your report."
    }
  }
} end'
