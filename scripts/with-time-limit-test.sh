#!/usr/bin/env bash
# Self-test for scripts/with-time-limit.sh (scripts/lib/time-limit.sh). Offline, about 20 seconds.
# Run from anywhere:
#
#   scripts/with-time-limit-test.sh
set -euo pipefail

limit="$(cd "$(dirname "$0")" && pwd)/with-time-limit.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failures=0
export TIME_LIMIT_GRACE=3

ok() { echo "ok   $*"; }
not_ok() {
  echo "FAIL $*"
  failures=$((failures + 1))
}

# In time: the command's own status and output.
status=0
out="$("$limit" 5s sh -c 'echo hello; exit 3')" || status=$?
if [ "$status" = 3 ] && [ "$out" = hello ]; then ok "a command in time keeps its status and output"; else
  not_ok "in time: status $status, output '$out'"
fi

# Past the limit: stopped, 124, and the reason on stderr.
status=0
"$limit" 1s sleep 30 2>"$tmp/err" || status=$?
if [ "$status" = 124 ] && grep 'stopped after 1s' "$tmp/err" >/dev/null; then
  ok "a command past the limit is stopped with 124, saying so"
else
  not_ok "past the limit: status $status, stderr: $(cat "$tmp/err")"
fi

# Nothing it started keeps running: a background child and a foreground grandchild.
"$limit" 1s sh -c "sleep 300 & echo \$! >'$tmp/bg'; sh -c 'echo \$\$ >\"$tmp/fg\"; sleep 300'" \
  2>/dev/null || true
left=""
for pid in $(cat "$tmp/bg" "$tmp/fg" 2>/dev/null); do
  if kill -0 "$pid" 2>/dev/null; then left="$left $pid"; fi
done
if [ -s "$tmp/bg" ] && [ -s "$tmp/fg" ] && [ -z "$left" ]; then
  ok "nothing the command started keeps running"
else
  not_ok "processes left running:$left"
  for pid in $left; do kill "$pid" 2>/dev/null || true; done
fi

# Nothing keeps a pipe open: a reader of its output ends soon after the limit.
start="$(date +%s)"
{ "$limit" 1s sh -c 'sleep 300 & sleep 300' 2>/dev/null || true; } | cat >/dev/null
took=$(($(date +%s) - start))
if ((took < 15)); then ok "a pipe from the command closes once it is stopped (${took}s)"; else
  not_ok "the pipe stayed open ${took}s"
fi

# SIGTERM first, and time to clean up: a script's EXIT trap that takes a while (a test's `compose
# down`) runs to its end within TIME_LIMIT_GRACE.
TIME_LIMIT_GRACE=10 "$limit" 1s bash -c "trap 'sleep 6; echo cleaned >\"$tmp/trap\"' EXIT; sleep 300" \
  2>/dev/null || true
if [ "$(cat "$tmp/trap" 2>/dev/null)" = cleaned ]; then ok "a script's EXIT trap runs to its end when it is stopped"; else
  not_ok "the EXIT trap did not run to its end"
fi

# A fast command costs no second of polling.
start="$(date +%s)"
for _ in 1 2 3 4 5; do "$limit" 5s true; done
took=$(($(date +%s) - start))
if ((took < 3)); then ok "five fast commands take ${took}s"; else not_ok "five fast commands took ${took}s"; fi

# Durations: seconds or minutes; anything else is a usage error.
status=0
"$limit" 5 true 2>/dev/null || status=$?
if [ "$status" = 2 ]; then ok "a duration without a unit is refused"; else not_ok "'5' gave status $status"; fi
if "$limit" 1m true; then ok "minutes are accepted"; else not_ok "'1m' was refused"; fi

((failures == 0)) || {
  echo "$failures failure(s)"
  exit 1
}
