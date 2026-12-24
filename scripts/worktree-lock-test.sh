#!/usr/bin/env bash
# Self-test for scripts/lib/worktree-lock.sh, the lock check.sh and merge-gate.sh hold in their
# worktree. Uses folders in a temp directory as worktrees. Run from anywhere:
#
#   scripts/worktree-lock-test.sh
set -euo pipefail

lib="$(cd "$(dirname "$0")" && pwd)/lib"
source "$lib/within.sh"
tmp="$(mktemp -d)"
holders=()
cleanup() {
  ((${#holders[@]} == 0)) || kill "${holders[@]}" 2>/dev/null || true
  rm -rf "$tmp"
}
trap cleanup EXIT
failures=0
unset FAMILY_APP_CHECK_TOKEN # check.sh's own, when it runs this test

expect() { # expect <name> <command...>
  local name="$1"
  shift
  if "$@"; then
    echo "ok   $name"
  else
    echo "FAIL $name"
    failures=$((failures + 1))
  fi
}

# Takes the lock of worktree $2 as <name> $3, says so in <name>.in, starts a child that takes it too
# when <name>.child exists, and keeps the lock until <name>.go exists.
cat >"$tmp/holder.sh" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
source "$1/worktree-lock.sh"
trap leave_worktree_lock EXIT
enter_worktree_lock "$2" "$3"
touch "$4/$3.in"
[[ ! -e "$4/$3.child" ]] || bash "$0" "$1" "$2" child "$4"
[[ ! -e "$4/$3.child" ]] || touch "$4/$3.child-done"
until [[ -e "$4/$3.go" ]]; do sleep 0.1; done
SH

start() { # start <name> <worktree>: its pid is in $pid
  mkdir -p "$tmp/$2"
  bash "$tmp/holder.sh" "$lib" "$tmp/$2" "$1" "$tmp" >"$tmp/$1.out" 2>&1 &
  pid=$!
  holders+=("$pid")
}
has() { [[ -e "$tmp/$1" ]]; }
lacks() { [[ ! -e "$tmp/$1" ]]; }

touch "$tmp/a.child" "$tmp/child.go"
start a one
a=$pid
expect "a free lock is taken at once" within 10 has a.in
expect "the holder's child doesn't wait for it" within 10 has a.child-done
expect "and leaves it to the holder" grep -qx "pid=$a" "$tmp/one/.check.lock/owner"
start b one
expect "a second one waits and names the holder" within 10 grep -q "waiting for a (pid $a, since" "$tmp/b.out"
expect "it does not start meanwhile" lacks b.in
start c two
expect "another worktree has its own lock" within 10 has c.in
FAMILY_APP_CHECK_TOKEN=check-1-1 start d two
expect "a token that isn't the holder's lets nobody in" within 10 grep -q "waiting for c" "$tmp/d.out"
expect "nor later" lacks d.in
touch "$tmp/a.go"
expect "it starts when the holder ends" within 10 has b.in

# Killed without a chance to clean up.
kill -9 "$pid" "${holders[2]}"
wait "$pid" "${holders[2]}" 2>/dev/null || true
start e two
expect "a dead holder's lock is taken over" within 10 has e.in
touch "$tmp/b.go" "$tmp/e.go"
expect "the lock is gone after the last one" within 10 lacks two/.check.lock

if ((failures > 0)); then
  echo "worktree-lock-test: $failures failed" >&2
  exit 1
fi
echo "worktree-lock-test: all passed"
