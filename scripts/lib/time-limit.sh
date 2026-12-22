# Time limits for checks, sourced by check.sh and scripts/with-time-limit.sh: a check that runs far
# past its usual time is stuck (or the computer is out of memory), and is stopped rather than left
# holding the queue, Docker and memory. Works under macOS's bash 3.2.
#
#   run_with_time_limit <seconds> <command…>   runs the command (a shell function too) in a
#                                              subshell; past the limit stops it and returns 124
#
# Stopping: the process tree is noted first (a child outlives its parent and would no longer be
# found under it), then each of them gets SIGTERM, so a script's EXIT trap cleans up (a test's
# `compose down`); whatever still runs TIME_LIMIT_GRACE seconds later (default 60) gets SIGKILL. So
# nothing it started keeps running, and nothing keeps a pipe it writes to open. Self-test: scripts/with-time-limit-test.sh

# The process and all its descendants, one pid per line, parents first.
process_tree() {
  local child
  echo "$1"
  for child in $(pgrep -P "$1" 2>/dev/null || true); do
    process_tree "$child"
  done
}

# alive <pid>: the process runs (a zombie, ended but not yet waited for, does not count).
alive() {
  local stat
  stat="$(ps -o stat= -p "$1" 2>/dev/null || true)"
  [ -n "$stat" ] && [ "${stat#Z}" = "$stat" ]
}

# Stops the process and everything under it, as described above.
stop_process_tree() {
  local tree pid waited=0 left
  tree="$(process_tree "$1")"
  for pid in $tree; do kill -TERM "$pid" 2>/dev/null || true; done
  while ((waited < ${TIME_LIMIT_GRACE:-60})); do
    left=""
    for pid in $tree; do
      if alive "$pid"; then left=yes; fi
    done
    [ -n "$left" ] || return 0
    sleep 1
    waited=$((waited + 1))
  done
  for pid in $tree; do kill -KILL "$pid" 2>/dev/null || true; done
}

# run_with_time_limit <seconds> <command…>: the command's status, or 124 when it was stopped. Looks
# every 0.1 s at first, then every second, so a fast command ends at once.
run_with_time_limit() {
  local limit="$1" pid start nap=0.1 status
  shift
  start="$(date +%s)"
  (
    set -e
    "$@"
  ) &
  pid=$!
  while kill -0 "$pid" 2>/dev/null && alive "$pid"; do
    if (($(date +%s) - start >= limit)); then
      echo "time limit: stopped after ${limit}s: $*" >&2
      stop_process_tree "$pid"
      wait "$pid" 2>/dev/null || true
      return 124
    fi
    sleep "$nap"
    case "$nap" in
      0.1) nap=0.3 ;;
      0.3) nap=1 ;;
    esac
  done
  status=0
  wait "$pid" || status=$?
  return "$status"
}
