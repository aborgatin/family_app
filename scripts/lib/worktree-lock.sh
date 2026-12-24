# One check per worktree, sourced by check.sh and merge-gate.sh: whoever holds .check.lock at the
# repo root runs there alone. A second one waits for it; a `gradlew test` there fails at once, naming
# it (the lock in backend/build.gradle.kts). A lock whose process is gone is taken over.
#
# The holder's own children run under its lock: FAMILY_APP_CHECK_TOKEN carries its token, for
# check.sh's `gradlew test` and for merge-gate.sh's check.sh. Self-test:
# scripts/worktree-lock-test.sh

worktree_lock="" # the lock this process holds
worktree_lock_token=""

# enter_worktree_lock <root> <by>: returns once this process, or its caller, holds the lock of the
# worktree at <root>; <by> is the name others see. leave_worktree_lock ends it.
enter_worktree_lock() {
  local lock="$1/.check.lock" owner pid waiting=false
  if [[ -n "${FAMILY_APP_CHECK_TOKEN:-}" ]] &&
    grep -qxF "token=$FAMILY_APP_CHECK_TOKEN" "$lock/owner" 2>/dev/null; then
    return 0
  fi
  until mkdir "$lock" 2>/dev/null; do
    owner="$(cat "$lock/owner" 2>/dev/null || true)"
    pid="$(sed -n 's/^pid=//p' <<<"$owner")"
    if [[ -n "$pid" ]] && ! kill -0 "$pid" 2>/dev/null; then
      rm -rf "$lock" # stale: its process is gone
      continue
    fi
    if [[ -n "$pid" ]] && ! $waiting; then
      echo "${0##*/}: waiting for $(sed -n 's/^by=//p' <<<"$owner") (pid $pid, since" \
        "$(sed -n 's/^started=//p' <<<"$owner")) to finish in this worktree; Ctrl-C to give up." >&2
      waiting=true
    fi
    sleep 2
  done
  worktree_lock="$lock"
  worktree_lock_token="check-$$-$RANDOM"
  export FAMILY_APP_CHECK_TOKEN="$worktree_lock_token"
  printf 'pid=%s\nby=%s\nstarted=%s\ntoken=%s\n' "$$" "$2" "$(date +%Y-%m-%dT%H:%M:%S)" \
    "$worktree_lock_token" >"$lock/owner"
}

leave_worktree_lock() {
  if [[ -n "$worktree_lock" ]] &&
    grep -qx "token=$worktree_lock_token" "$worktree_lock/owner" 2>/dev/null; then
    rm -rf "$worktree_lock"
  fi
  worktree_lock=""
}
