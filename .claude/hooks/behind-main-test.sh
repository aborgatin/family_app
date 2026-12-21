#!/usr/bin/env bash
# Self-test of .claude/hooks/behind-main.sh. Builds throwaway repos in a temp directory. Prints one
# `ok` line per case; exits 1 on a failure.
set -euo pipefail

hook="$(cd "$(dirname "$0")" && pwd)/behind-main.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failed=0

commit() { git -C "$1" -c user.email=t@example.com -c user.name=t commit -q --allow-empty -m "$2"; }

check() { # <name> <expected output pattern, or empty for none> <repo>
  local out
  out="$("$hook" "$3" </dev/null)"
  if { [[ -z "$2" ]] && [[ -z "$out" ]]; } || { [[ -n "$2" ]] && grep -q "$2" <<<"$out"; }; then
    echo "ok $1"
  else
    echo "FAIL $1: got '$out'"
    failed=1
  fi
}

git init -q --bare -b main "$tmp/origin.git"
git clone -q "$tmp/origin.git" "$tmp/up" 2>/dev/null
commit "$tmp/up" first
git -C "$tmp/up" push -q origin main
git clone -q "$tmp/origin.git" "$tmp/work"
check "up to date: nothing" "" "$tmp/work"

commit "$tmp/up" second
commit "$tmp/up" third
git -C "$tmp/up" push -q origin main
check "behind: fetches and counts" "2 commit(s) behind origin/main" "$tmp/work"

git init -q -b main "$tmp/alone"
commit "$tmp/alone" only
check "no origin: nothing" "" "$tmp/alone"

exit "$failed"
