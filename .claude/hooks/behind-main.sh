#!/usr/bin/env bash
# Claude Code SessionStart hook: fetches origin's main and, when this branch is behind it, says so
# in the session's context. A worktree left behind main reads stale docs, mock-ups and migration
# numbers as current: a grill once quoted mock-ups that main had already fixed. Prints nothing when
# the branch is up to date, or when there is no origin or no network (the fetch is skipped then).
# Wired in .claude/settings.json; runs in the directory given as $1, else $CLAUDE_PROJECT_DIR.
#
# Self-test: .claude/hooks/behind-main-test.sh
set -uo pipefail

cd "${1:-${CLAUDE_PROJECT_DIR:-.}}" 2>/dev/null || exit 0
git rev-parse --verify -q HEAD >/dev/null || exit 0
GIT_TERMINAL_PROMPT=0 git fetch -q origin main 2>/dev/null
git rev-parse --verify -q origin/main >/dev/null || exit 0
behind="$(git rev-list --count HEAD..origin/main)"
((behind > 0)) || exit 0
echo "This branch is $behind commit(s) behind origin/main. Docs, mock-ups and migration numbers" \
  "here may be stale: merge origin/main before relying on them (git log HEAD..origin/main)."
