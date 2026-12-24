# The queue of this computer's full checks, sourced by check.sh and merge-gate.sh: lint, the backend
# tests (a JVM and PostgreSQL) and the web tests of several worktrees at once run a laptop out of
# memory, and tests then fail from load. One check runs its heavy steps at a time; CHECK_MAX_RUNS allows more.
#
# A turn is a symlink ~/.cache/family-app/check-queue/turn-<n> whose target is the text
# "<pid>|<worktree>|<started>": made in one step, so it is never seen half-written. A turn whose
# process is gone (or whose pid is another program's by now) is taken over. Waiting checks try
# every CHECK_QUEUE_POLL seconds, in no fixed order.
#
# The holder's own children run under its turn: FAMILY_APP_CHECK_TURN carries its text, and a check
# that finds that text on a turn goes on at once and leaves the turn to its caller (merge-gate.sh
# holds one turn from the fetch to the push, over the check.sh it starts).
# Self-test: scripts/check-queue-test.sh

check_queue_dir="${CHECK_QUEUE_DIR:-${XDG_CACHE_HOME:-$HOME/.cache}/family-app/check-queue}"
check_turn="" # the symlink this process holds
check_turn_text=""

# enter_check_queue <worktree>: returns once this process has a turn; leave_check_queue ends it.
enter_check_queue() {
  local n turn text pid command busy said="" next=0
  if [[ -n "${FAMILY_APP_CHECK_TURN:-}" ]]; then
    for turn in "$check_queue_dir"/turn-*; do
      [[ "$(readlink "$turn" || true)" != "$FAMILY_APP_CHECK_TURN" ]] || return 0
    done
  fi
  check_turn_text="$$|$1|$(date +%Y-%m-%dT%H:%M:%S)"
  mkdir -p "$check_queue_dir"
  while true; do
    busy=""
    for ((n = 1; n <= ${CHECK_MAX_RUNS:-1}; n++)); do
      turn="$check_queue_dir/turn-$n"
      text="$(readlink "$turn" || true)"
      if [[ -n "$text" ]]; then
        pid="${text%%|*}"
        command="$(ps -o command= -p "$pid" 2>/dev/null || true)"
        if [[ "$command" == *check.sh* || "$command" == *merge-gate.sh* ]]; then
          text="${text#*|}"
          busy+="${busy:+, }${text%|*} (pid $pid, since ${text##*|})"
          continue
        fi
        # Stale. Unless another waiting check has just taken it over:
        [[ "$(readlink "$turn" || true)" != "$pid|"* ]] || rm -f "$turn"
      fi
      if ln -s "$check_turn_text" "$turn" 2>/dev/null; then
        check_turn="$turn"
        export FAMILY_APP_CHECK_TURN="$check_turn_text"
        [[ -z "$said" ]] || echo "${0##*/}: its turn now, going on." >&2
        return 0
      fi
    done
    # Said again every minute, so a waiting check doesn't look stuck.
    if [[ -n "$busy" ]] && ((SECONDS >= next)); then
      echo "${0##*/}: waiting for its turn (one full check at a time on this computer;" \
        "CHECK_MAX_RUNS allows more). Running: $busy" >&2
      said=true
      next=$((SECONDS + 60))
    fi
    sleep "${CHECK_QUEUE_POLL:-2}"
  done
}

leave_check_queue() {
  if [[ -n "$check_turn" && "$(readlink "$check_turn" || true)" == "$check_turn_text" ]]; then
    rm -f "$check_turn"
  fi
  check_turn=""
}
