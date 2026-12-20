#!/usr/bin/env bash
# Claude Code PreToolUse hook (Bash): refuses `pkill` and `killall`. They match processes by name
# across the whole machine, so `pkill -f 'gradlew.*test'` in one worktree killed the Gradle runs of
# parallel agents and other sessions. Stop your own process instead: `kill <pid>` of a process you
# started, or TaskStop for a background task. Wired in .claude/settings.json.
#
# Matches the commands in command position (start, after ; & | ( or sudo/xargs/exec), so text that
# only mentions them, such as `grep pkill`, passes.
#
# Reads the hook's JSON on stdin; exit 2 with a reason on stderr blocks the call.
#
# Self-test: .claude/hooks/no-pattern-kill-test.sh
set -euo pipefail

command="$(jq -r '.tool_input.command // ""')"
if grep -Eq '(^|[;&|(]|sudo|xargs|exec)[[:space:]]*(pkill|killall)([[:space:]]|$)' <<<"$command"; then
  echo "pkill/killall match processes of other worktrees and sessions. Stop only what you started: kill <pid>, or TaskStop for a background task." >&2
  exit 2
fi
