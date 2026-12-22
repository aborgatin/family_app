#!/usr/bin/env bash
# Runs one command with a time limit, and stops it, with everything it started, once the limit is
# past: for a check or test run by hand that may hang (scripts/lib/time-limit.sh says how it stops).
# The command's output and exit status are unchanged; past the limit it exits 124 and says so on
# stderr. <duration> is seconds or minutes: 90s, 5m.
#
#   scripts/with-time-limit.sh 5m scripts/backup-restore-test.sh <tag>
#
# Usual times and limits: docs/agents/ticket-checks.md. Self-test: scripts/with-time-limit-test.sh
set -euo pipefail

usage() {
  echo "usage: $0 <duration: 90s | 5m> <command> [args...]" >&2
  exit 2
}
(($# >= 2)) || usage
case "$1" in
  *[0-9]s) seconds="${1%s}" ;;
  *[0-9]m) seconds="$((${1%m} * 60))" ;;
  *) usage ;;
esac
[[ "$seconds" =~ ^[0-9]+$ ]] || usage
shift

# shellcheck source=scripts/lib/time-limit.sh
. "$(dirname "$0")/lib/time-limit.sh"
run_with_time_limit "$seconds" "$@"
