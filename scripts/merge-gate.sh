#!/usr/bin/env bash
# Merges this worktree's branch into an integration branch, one merge at a time on this computer:
#
#   scripts/merge-gate.sh <integration branch>   # its name on origin, e.g. ab-links
#
# Run it in the merger's worktree with everything committed. First, without a turn, what takes seconds
# and fails most often:
#   1. fetches, and merges the integration branch's tip into HEAD;
#   2. scripts/check-migrations.sh against main, then against that tip. A migration that is only on the
#      integration branch may be renumbered there once main has taken its version.
# Then it waits for its turn in the queue of full checks (scripts/lib/check-queue.sh), ahead of the
# plain checks that wait, and holds it to the end, so no other merge moves the branch while this one
# is checked:
#   3. 1 and 2 again: main or the branch may have moved during the wait;
#   4. scripts/check.sh --changed, under this turn;
#   5. pushes the commit it checked to the integration branch, without force. Leave the worktree as it
#      is until then: a change made during the check stops it.
#
# Exit 0: merged and pushed. Exit 1: nothing was pushed, the last line says why, and the turn is free
# again (stopped by a signal, it may have pushed already: look at the branch on origin):
#   - a conflict: the merge is undone; merge origin/<integration branch> by hand, commit, run again;
#   - a red check, of the migrations too: the merge commit stays; fix the cause, commit, run again;
#   - a refused push: something pushed outside the gate; run again.
# It refuses main (that merge is the human's, in the PR) and a worktree with uncommitted changes.
#
# Self-test: scripts/merge-gate-test.sh
set -euo pipefail

die() {
  echo "merge-gate.sh: $*" >&2
  exit 1
}

if [[ $# -ne 1 || "$1" == -* ]]; then
  echo "usage: $0 <integration branch>" >&2
  exit 2
fi
branch="$1"
[[ "$branch" != main ]] || die "refused: main takes work only through a PR the human merges."

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
source "$root/scripts/lib/worktree-lock.sh"
source "$root/scripts/lib/check-queue.sh"

require_clean() {
  [[ -z "$(git status --porcelain)" ]] ||
    die "refused: uncommitted changes in $root; commit them first (what is checked must be what is pushed)."
}
require_clean

trap 'leave_check_queue; leave_worktree_lock' EXIT
trap 'exit 130' INT TERM
# The lock before the turn, the order check.sh takes them in: the other way round, this and a
# check.sh in the same worktree would wait for each other.
enter_worktree_lock "$root" scripts/merge-gate.sh

# Merges the integration branch's tip as it is now, and guards the migrations of the result.
merge_tip() {
  local conflicts
  echo "=== merge origin/$branch"
  git fetch -q origin main "+refs/heads/$branch:refs/remotes/origin/$branch" ||
    die "could not fetch the branch '$branch' from origin (give its name there, e.g. ab-links); nothing pushed."
  if ! git merge --no-edit "origin/$branch"; then
    conflicts="$(git diff --name-only --diff-filter=U | paste -sd ' ' -)"
    git merge --abort 2>/dev/null || true
    [[ -n "$conflicts" ]] || die "git could not merge origin/$branch (see above); nothing pushed."
    die "conflict with origin/$branch in: $conflicts. The merge is undone, nothing pushed."
  fi
  echo "=== migrations against origin/main and origin/$branch"
  scripts/check-migrations.sh origin/main ||
    die "check-migrations.sh failed against origin/main; nothing pushed."
  scripts/check-migrations.sh "origin/$branch" origin/main ||
    die "check-migrations.sh failed against origin/$branch; nothing pushed."
}

merge_tip
# Always the first turn, however many checks may run together: two gates never do.
CHECK_MAX_RUNS=1 enter_check_queue "$root" merge
require_clean # the wait may have been long
merge_tip
checked="$(git rev-parse HEAD)"
scripts/check.sh --changed || die "check.sh --changed failed; nothing pushed."

# check.sh read the files as they were while it ran, for minutes.
[[ "$(git rev-parse HEAD)" == "$checked" && -z "$(git status --porcelain)" ]] ||
  die "the worktree changed during the check, so it says nothing of $checked; commit what is meant and run again. Nothing pushed."

echo "=== push to $branch"
git push origin "$checked:refs/heads/$branch" ||
  die "the push to $branch was refused (see above); nothing pushed."
echo "merge-gate.sh: merged and pushed $checked to $branch"
