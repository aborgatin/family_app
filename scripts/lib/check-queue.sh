# The queue of this computer's full checks, sourced by check.sh and merge-gate.sh: lint, the backend
# tests (a JVM and PostgreSQL) and the web tests of several worktrees at once run a laptop out of
# memory, and tests then fail from load. One check runs its heavy steps at a time; CHECK_MAX_RUNS allows more.
#
# A turn is a symlink ~/.cache/family-app/check-queue/turn-<n> whose target is the text
# "<pid>|<worktree>|<started>": made in one step, so it is never seen half-written. A turn whose
# process is gone (or whose pid is another program's by now) is taken over.
#
# A waiting check stands in line with a symlink too, wait-<0|1>-<seconds>-<pid>, whose target is
# "<pid>|<worktree>|<its CHECK_MAX_RUNS>". The names sort as the line does: merges (0) before checks
# (1), since a merge holds up the tickets behind it, then whoever came first. Every CHECK_QUEUE_POLL
# seconds each tries the turns nobody ahead of it could take. A place whose process is gone is
# dropped.
#
# The holder's own children run under its turn: FAMILY_APP_CHECK_TURN carries its text, and a check
# that finds that text on a turn goes on at once and leaves the turn to its caller (merge-gate.sh
# holds one turn from the fetch to the push, over the check.sh it starts).
# Self-test: scripts/check-queue-test.sh

check_queue_dir="${CHECK_QUEUE_DIR:-${XDG_CACHE_HOME:-$HOME/.cache}/family-app/check-queue}"
check_turn="" # the symlink this process holds
check_turn_text=""
check_place="" # the symlink it waits in line with

# runs_check <pid>: whether the process is there and still a check, not another program by now.
runs_check() {
  local command
  command="$(ps -o command= -p "$1" 2>/dev/null || true)"
  [[ "$command" == *check.sh* || "$command" == *merge-gate.sh* ]]
}

# count_ahead <n>: sets $ahead to how many checks before this one in the line could take turn <n>.
count_ahead() {
  local place text
  ahead=0
  for place in "$check_queue_dir"/wait-*; do
    [[ "$place" != "$check_place" ]] || return 0
    text="$(readlink "$place" || true)"
    [[ -n "$text" ]] || continue
    if ! runs_check "${text%%|*}"; then
      rm -f "$place"
    elif ((${text##*|} >= $1)); then
      ahead=$((ahead + 1))
    fi
  done
}

# enter_check_queue <worktree> [merge]: returns once this process has a turn, a merge before the
# checks that wait; leave_check_queue ends it.
enter_check_queue() {
  local n turn text pid busy ahead line=1 said="" next=0 max="${CHECK_MAX_RUNS:-1}"
  if [[ -n "${FAMILY_APP_CHECK_TURN:-}" ]]; then
    for turn in "$check_queue_dir"/turn-*; do
      [[ "$(readlink "$turn" || true)" != "$FAMILY_APP_CHECK_TURN" ]] || return 0
    done
  fi
  [[ "${2:-}" != merge ]] || line=0
  check_turn_text="$$|$1|$(date +%Y-%m-%dT%H:%M:%S)"
  mkdir -p "$check_queue_dir"
  check_place="$check_queue_dir/wait-$line-$(date +%s)-$(printf %07d "$$")"
  ln -sfn "$$|$1|$max" "$check_place"
  while true; do
    busy=""
    for ((n = 1; n <= max; n++)); do
      turn="$check_queue_dir/turn-$n"
      text="$(readlink "$turn" || true)"
      if [[ -n "$text" ]]; then
        pid="${text%%|*}"
        if runs_check "$pid"; then
          text="${text#*|}"
          busy+="${busy:+, }${text%|*} (pid $pid, since ${text##*|})"
          continue
        fi
        # Stale. Unless another waiting check has just taken it over:
        [[ "$(readlink "$turn" || true)" != "$pid|"* ]] || rm -f "$turn"
      fi
      count_ahead "$n"
      ((ahead == 0)) || continue
      if ln -s "$check_turn_text" "$turn" 2>/dev/null; then
        check_turn="$turn"
        rm -f "$check_place"
        check_place=""
        export FAMILY_APP_CHECK_TURN="$check_turn_text"
        [[ -z "$said" ]] || echo "${0##*/}: its turn now, going on." >&2
        return 0
      fi
    done
    # Said again every minute, so a waiting check doesn't look stuck.
    if [[ -n "$busy" ]] && ((SECONDS >= next)); then
      count_ahead 1
      echo "${0##*/}: waiting for its turn (one full check at a time on this computer;" \
        "CHECK_MAX_RUNS allows more), $ahead ahead in the line. Running: $busy" >&2
      said=true
      next=$((SECONDS + 60))
    fi
    sleep "${CHECK_QUEUE_POLL:-2}"
  done
}

leave_check_queue() {
  [[ -z "$check_place" ]] || rm -f "$check_place"
  check_place=""
  if [[ -n "$check_turn" && "$(readlink "$check_turn" || true)" == "$check_turn_text" ]]; then
    rm -f "$check_turn"
  fi
  check_turn=""
}
