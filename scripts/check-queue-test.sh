#!/usr/bin/env bash
# Self-test for scripts/lib/check-queue.sh, the queue check.sh's heavy steps wait in. Uses a queue
# folder of its own in a temp directory, so it never touches a real check's turn. Run from anywhere:
#
#   scripts/check-queue-test.sh
set -euo pipefail

lib="$(cd "$(dirname "$0")" && pwd)/lib/check-queue.sh"
source "${lib%/*}/within.sh"
tmp="$(mktemp -d)"
holders=()
cleanup() {
  ((${#holders[@]} == 0)) || kill "${holders[@]}" 2>/dev/null || true
  rm -rf "$tmp"
}
trap cleanup EXIT
failures=0
export CHECK_QUEUE_POLL=0.1

ok() { echo "ok   $1"; }
fail() {
  echo "FAIL $1"
  failures=$((failures + 1))
}

# A stand-in for check.sh: takes a turn, says so in <name>.in, keeps it until <name>.go exists.
cat >"$tmp/check.sh" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
source "$1"
trap leave_check_queue EXIT
trap 'exit 130' INT TERM
enter_check_queue "/worktrees/$2" ${4:-}
touch "$3/$2.in"
until [[ -e "$3/$2.go" ]]; do sleep 0.1; done
SH

# start <name> <queue folder> [merge]: runs the stand-in in the background; its pid is in $pid.
start() {
  CHECK_QUEUE_DIR="$2" bash "$tmp/check.sh" "$lib" "$1" "$tmp" ${3:-} >"$tmp/$1.out" 2>&1 &
  pid=$!
  holders+=("$pid")
}

start a "$tmp/q1"
a=$pid
within 10 test -e "$tmp/a.in" && ok "a free queue is entered at once" || fail "a free queue is entered at once"
start b "$tmp/q1"
b=$pid
within 10 grep -q "waiting for its turn" "$tmp/b.out" &&
  grep -q "/worktrees/a (pid $a, since" "$tmp/b.out" &&
  ok "a second check waits and names the one running" ||
  fail "a second check waits and names the one running: $(cat "$tmp/b.out")"
[[ ! -e "$tmp/b.in" ]] && ok "it does not start meanwhile" || fail "it does not start meanwhile"
touch "$tmp/a.go"
within 10 test -e "$tmp/b.in" && ok "it starts when the first ends" || fail "it starts when the first ends"

# Killed without a chance to clean up, as in a restart of the computer.
kill -9 "$b"
wait "$b" 2>/dev/null || true
start c "$tmp/q1"
within 10 test -e "$tmp/c.in" && ok "a dead check's turn is taken over" || fail "a dead check's turn is taken over"
touch "$tmp/c.go"

# After a restart the pid may belong to some other program.
mkdir -p "$tmp/q2"
sleep 60 &
other=$!
disown "$other" # so bash doesn't report the kill in cleanup
holders+=("$other")
ln -s "$other|/worktrees/old|2026-01-01T00:00:00" "$tmp/q2/turn-1"
start d "$tmp/q2"
within 10 test -e "$tmp/d.in" && ok "a turn whose pid is now another program is taken over" ||
  fail "a turn whose pid is now another program is taken over"
touch "$tmp/d.go"

# scripts/merge-gate.sh holds the turn over the check.sh it starts.
cat >"$tmp/merge-gate.sh" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
source "$1"
trap leave_check_queue EXIT
enter_check_queue "/worktrees/gate"
touch "$2/gate.in"
bash "$2/check.sh" "$1" inner "$2"
touch "$2/gate.inner-done"
until [[ -e "$2/gate.go" ]]; do sleep 0.1; done
SH
touch "$tmp/inner.go"
CHECK_QUEUE_DIR="$tmp/q4" bash "$tmp/merge-gate.sh" "$lib" "$tmp" >"$tmp/gate.out" 2>&1 &
holders+=("$!")
within 10 test -e "$tmp/gate.inner-done" && ok "a check doesn't wait for the turn its caller holds" ||
  fail "a check doesn't wait for the turn its caller holds: $(cat "$tmp/gate.out")"
start h "$tmp/q4"
within 10 grep -q "Running: /worktrees/gate" "$tmp/h.out" && [[ ! -e "$tmp/h.in" ]] &&
  ok "the caller still holds it afterwards" || fail "the caller still holds it afterwards: $(cat "$tmp/h.out")"
touch "$tmp/gate.go" "$tmp/h.go"
within 10 test -e "$tmp/h.in" && ok "and gives it back when it ends" || fail "and gives it back when it ends"

# The caller's turn counts only while it is held: here it is long gone.
start i "$tmp/q5"
within 10 test -e "$tmp/i.in"
FAMILY_APP_CHECK_TURN="1|/worktrees/gate|2026-01-01T00:00:00" start j "$tmp/q5"
within 10 grep -q "waiting for its turn" "$tmp/j.out" && [[ ! -e "$tmp/j.in" ]] &&
  ok "a turn the caller no longer holds lets nobody in" || fail "a turn the caller no longer holds lets nobody in"
touch "$tmp/i.go" "$tmp/j.go"

export CHECK_MAX_RUNS=2
start e "$tmp/q3"
start f "$tmp/q3"
within 10 test -e "$tmp/e.in" && within 10 test -e "$tmp/f.in" && ok "CHECK_MAX_RUNS=2 lets two run" ||
  fail "CHECK_MAX_RUNS=2 lets two run"
start g "$tmp/q3"
within 10 grep -q "waiting for its turn" "$tmp/g.out" && [[ ! -e "$tmp/g.in" ]] &&
  ok "and the third waits" || fail "and the third waits"
touch "$tmp/e.go" "$tmp/f.go" "$tmp/g.go"
within 10 test -e "$tmp/g.in" || fail "the third starts at last"

unset CHECK_MAX_RUNS

# The line: k runs; l, then m wait; n, a merge, comes last. (A place counts whole seconds.)
start k "$tmp/q6"
within 10 test -e "$tmp/k.in"
for name in l m n; do
  start "$name" "$tmp/q6" "$([[ "$name" != n ]] || echo merge)"
  within 10 grep -q "waiting for its turn" "$tmp/$name.out"
  sleep 1.1
done
grep -q "1 ahead in the line" "$tmp/m.out" && ok "a waiting check says how many are ahead" ||
  fail "a waiting check says how many are ahead: $(cat "$tmp/m.out")"
touch "$tmp/k.go"
within 10 test -e "$tmp/n.in" && [[ ! -e "$tmp/l.in" && ! -e "$tmp/m.in" ]] &&
  ok "a merge goes before the checks that wait" || fail "a merge goes before the checks that wait"
touch "$tmp/n.go"
within 10 test -e "$tmp/l.in" && [[ ! -e "$tmp/m.in" ]] &&
  ok "then the check that came first" || fail "then the check that came first"
# o and p wait behind m; o is killed in the line, m stopped by a signal it handles.
start o "$tmp/q6"
o=$pid
within 10 grep -q "waiting for its turn" "$tmp/o.out"
sleep 1.1
start p "$tmp/q6"
within 10 grep -q "2 ahead in the line" "$tmp/p.out" || fail "p waits behind two"
kill -9 "$o"
wait "$o" 2>/dev/null || true
kill "$(readlink "$tmp"/q6/wait-1-* | sed -n 's/|.*\/m|.*//p')"
touch "$tmp/l.go"
within 10 test -e "$tmp/p.in" && [[ ! -e "$tmp/m.in" ]] && ok "those who left the line hold up nobody" ||
  fail "those who left the line hold up nobody"
touch "$tmp/p.go"
[[ -z "$(ls "$tmp/q6" | grep wait- || true)" ]] && ok "and leave no place behind" ||
  fail "and leave no place behind: $(ls "$tmp/q6")"

if ((failures > 0)); then
  echo "check-queue-test: $failures failed" >&2
  exit 1
fi
echo "check-queue-test: all passed"
