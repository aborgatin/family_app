#!/usr/bin/env bash
# Self-test for scripts/merge-gate.sh. Builds throwaway repos (a bare origin, the merger's clone,
# another merger's clone) and a queue folder in a temp directory, with a stand-in for check.sh, so it
# never touches this checkout, a real origin or a real check's turn. Run from anywhere:
#
#   scripts/merge-gate-test.sh
set -euo pipefail

scripts="$(cd "$(dirname "$0")" && pwd)"
source "$scripts/lib/within.sh"
tmp="$(mktemp -d)"
holder=""
cleanup() {
  [[ -z "$holder" ]] || kill "$holder" 2>/dev/null || true
  rm -rf "$tmp"
}
trap cleanup EXIT
failures=0
export CHECK_QUEUE_POLL=0.1 CHECK_MAX_RUNS=1
# Only the repos' own settings: no signing, hooks or merge options of whoever runs this.
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null
export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.com
export GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.com
# When check.sh runs this test, its own lock and turn are not the ones under test.
unset FAMILY_APP_CHECK_TOKEN FAMILY_APP_CHECK_TURN

# expect <name> <command...>: the command succeeds; on failure shows the gate's output.
expect() {
  local name="$1"
  shift
  if "$@"; then
    echo "ok   $name"
  else
    echo "FAIL $name"
    sed 's/^/     | /' "$dir/out"
    failures=$((failures + 1))
  fi
}

# commit <repo> <file> <text>
commit() {
  echo "$3" >"$1/$2"
  git -C "$1" add -A
  git -C "$1" commit -qm "$2: $3"
}

# new_case <name>: $dir/origin.git with main and ab-integration; $dir/work, the merger's worktree, a
# commit ahead of it (work.txt); $dir/other, another merger's clone; a queue of its own.
new_case() {
  dir="$tmp/$1"
  mkdir -p "$dir"
  export CHECK_QUEUE_DIR="$dir/queue" CASE_DIR="$dir"
  git init -q --bare -b main "$dir/origin.git"
  git init -q -b main "$dir/work"
  mkdir -p "$dir/work/scripts" "$dir/work/backend/src/main/resources/db/migration"
  cp -R "$scripts/lib" "$scripts/merge-gate.sh" "$scripts/check-migrations.sh" "$dir/work/scripts/"
  # Takes the worktree's lock and a turn as check.sh does, notes what it checked, then does what the
  # case asks: during-check runs meanwhile, red fails it.
  cat >"$dir/work/scripts/check.sh" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
source "$root/scripts/lib/worktree-lock.sh"
source "$root/scripts/lib/check-queue.sh"
trap 'leave_check_queue; leave_worktree_lock' EXIT
enter_worktree_lock "$root" scripts/check.sh
enter_check_queue "$root"
echo "$*" >"$CASE_DIR/check-args"
ls "$root" >"$CASE_DIR/checked"
[[ ! -e "$CASE_DIR/during-check" ]] || bash "$CASE_DIR/during-check"
[[ ! -e "$CASE_DIR/red" ]]
SH
  chmod +x "$dir/work/scripts/check.sh"
  echo .check.lock/ >"$dir/work/.gitignore"
  echo "create table a (id int);" >"$dir/work/backend/src/main/resources/db/migration/V1__a.sql"
  commit "$dir/work" shared.txt base
  git -C "$dir/work" remote add origin "$dir/origin.git"
  git -C "$dir/work" push -q origin main main:ab-integration
  git clone -q -b ab-integration "$dir/origin.git" "$dir/other"
  git -C "$dir/work" checkout -qb ab-ticket
  commit "$dir/work" work.txt work
}

other_merges() { # other_merges <file> <text>: another merger's commit lands on ab-integration
  commit "$dir/other" "$1" "$2"
  git -C "$dir/other" push -q origin ab-integration
}

gate() { # gate <args...>: runs the gate to its end; its exit code is in $status
  status=0
  "$dir/work/scripts/merge-gate.sh" "$@" >"$dir/out" 2>&1 || status=$?
}
tip() { git -C "$dir/origin.git" rev-parse "${1:-ab-integration}"; }
on_tip() { git -C "$dir/origin.git" cat-file -e "ab-integration:$1" 2>/dev/null; }
says() { grep -q -- "$1" "$dir/out"; }
passed() { ((status == 0)); }
failed() { ((status != 0)); }
not() { ! "$@"; }
tip_is() { [[ "$(tip)" == "$1" ]]; }
not_checked() { [[ ! -e "$dir/checked" ]]; }
clean() { [[ -z "$(git -C "$dir/work" status --porcelain)" ]]; }
turn_free() { [[ ! -L "$dir/queue/turn-1" && ! -e "$dir/work/.check.lock" ]]; }

new_case merges
gate ab-integration
expect "a green merge ends with exit 0" passed
expect "and is pushed" on_tip work.txt
expect "after check.sh --changed" grep -qx -- --changed "$dir/check-args"
expect "the turn is free after it" turn_free

# hold_turn: another worktree's check takes the turn, until $dir/go exists; its pid is in $holder.
hold_turn() {
  cat >"$dir/check.sh" <<'SH'
source "$1"
trap leave_check_queue EXIT
enter_check_queue /worktrees/elsewhere
until [[ -e "$CASE_DIR/go" ]]; do sleep 0.1; done
SH
  bash "$dir/check.sh" "$scripts/lib/check-queue.sh" &
  holder=$!
  within 10 test -L "$dir/queue/turn-1"
}

new_case waits
hold_turn
gate ab-integration &
gate_run=$!
expect "it waits for its turn" within 10 says "waiting for its turn"
other_merges other.txt meanwhile
touch "$dir/go"
wait "$gate_run" "$holder"
holder=""
expect "a tip that moved while it waited is in what it checks" grep -qx other.txt "$dir/checked"
expect "and both are on the branch" on_tip other.txt
expect "with its own work" on_tip work.txt

# A check.sh left running in the merger's worktree has its lock and waits for a turn.
new_case same-worktree
hold_turn
"$dir/work/scripts/check.sh" >"$dir/first-check" 2>&1 &
check_run=$!
within 10 grep -q "waiting for its turn" "$dir/first-check"
"$dir/work/scripts/merge-gate.sh" ab-integration >"$dir/out" 2>&1 &
gate_run=$!
within 10 says "waiting for scripts/check.sh" || true
touch "$dir/go"
expect "it and a check.sh of its own worktree don't wait for each other" within 15 on_tip work.txt
wait "$holder"
holder=""
kill "$gate_run" "$check_run" 2>/dev/null || true # still there only when they do
wait

new_case conflict
other_merges work.txt theirs
before="$(tip)"
gate ab-integration
expect "a conflict fails" failed
expect "it says so and names the file" says "conflict.*work.txt"
expect "nothing is checked" not_checked
expect "nothing is pushed" tip_is "$before"
expect "the worktree is left clean" clean
expect "the turn is free after a conflict" turn_free

new_case red
before="$(tip)"
touch "$dir/red"
gate ab-integration
expect "a red check fails" failed
expect "it says so" says "check.sh --changed failed"
expect "nothing is pushed after a red check" tip_is "$before"
expect "the turn is free after a red check" turn_free

sql=backend/src/main/resources/db/migration
main_merges() { # main_merges <file> <text>: a commit lands on main
  git -C "$dir/other" checkout -q main
  commit "$dir/other" "$1" "$2"
  git -C "$dir/other" push -q origin main
  git -C "$dir/other" checkout -q ab-integration
}
# start_gate: the gate in the background, its pid in $gate_run; finish_gate waits for its end.
start_gate() {
  "$dir/work/scripts/merge-gate.sh" ab-integration >"$dir/out" 2>&1 &
  gate_run=$!
}
finish_gate() {
  status=0
  wait "$gate_run" || status=$?
}
ended() { ! kill -0 "$gate_run" 2>/dev/null; }
release_turn() {
  touch "$dir/go"
  wait "$holder"
  holder=""
}
# refused_migration <what>: the last gate stopped at the migration guard.
refused_migration() {
  expect "$1 fails" failed
  expect "it says so" says "check-migrations.sh failed"
  expect "nothing is checked" not_checked
  expect "nothing is pushed after a red migration check" tip_is "$before"
}

# A guard of a second doesn't wait for a turn of minutes.
new_case migration
other_merges "$sql/V2__theirs.sql" "create table b (id int);"
before="$(tip)"
commit "$dir/work" "$sql/V2__ours.sql" "create table c (id int);"
hold_turn
start_gate
expect "a migration that clashes with the branch's is found before the turn" within 10 ended
expect "without waiting for it" not says "waiting for its turn"
release_turn
finish_gate
refused_migration "it"
expect "the turn is free after a red migration check" turn_free

new_case migration-main
main_merges "$sql/V2__theirs.sql" "create table b (id int);"
before="$(tip)"
commit "$dir/work" "$sql/V2__ours.sql" "create table c (id int);"
hold_turn
start_gate
expect "one that clashes with main's is found before the turn too" within 10 ended
release_turn
finish_gate
refused_migration "it"
expect "it names main" says "against origin/main"

for moved in main ab-integration; do
  new_case "migration-late-$moved"
  commit "$dir/work" "$sql/V2__ours.sql" "create table c (id int);"
  hold_turn
  start_gate
  within 10 says "waiting for its turn"
  if [[ "$moved" == main ]]; then
    main_merges "$sql/V2__theirs.sql" "create table b (id int);"
  else
    other_merges "$sql/V2__theirs.sql" "create table b (id int);"
  fi
  before="$(tip)"
  release_turn
  finish_gate
  refused_migration "a version $moved took during the wait"
done

# renumber_case <name>: V2 and V3 are the integration branch's own, main has taken V2, and the
# merger's worktree has both merged in and ours renumbered to V3 and V4.
renumber_case() {
  new_case "$1"
  other_merges "$sql/V2__first.sql" "create table first (id int);"
  other_merges "$sql/V3__second.sql" "create table second (id int);"
  main_merges "$sql/V2__mains.sql" "create table mains (id int);"
  before="$(tip)"
  git -C "$dir/work" pull -q --no-rebase --no-edit origin ab-integration
  git -C "$dir/work" pull -q --no-rebase --no-edit origin main
  git -C "$dir/work" mv "$sql/V3__second.sql" "$sql/V4__second.sql"
  git -C "$dir/work" mv "$sql/V2__first.sql" "$sql/V3__first.sql"
  git -C "$dir/work" commit -qm renumber
}
renumber_case renumbered
gate ab-integration
expect "the integration branch's migrations renumbered above main's pass" passed
expect "and are pushed" on_tip "$sql/V4__second.sql"

renumber_case renumbered-and-changed
commit "$dir/work" "$sql/V3__first.sql" "create table first (id bigint);"
gate ab-integration
refused_migration "a renumbered migration that changed too"

renumber_case renumbered-main
git -C "$dir/work" mv "$sql/V2__mains.sql" "$sql/V5__mains.sql"
git -C "$dir/work" commit -qm "renumber main's"
gate ab-integration
refused_migration "a renumbered migration of main"
expect "it names main" says "against origin/main"

new_case renumbered-needlessly
other_merges "$sql/V2__first.sql" "create table first (id int);"
before="$(tip)"
git -C "$dir/work" pull -q --no-rebase --no-edit origin ab-integration
git -C "$dir/work" mv "$sql/V2__first.sql" "$sql/V3__first.sql"
git -C "$dir/work" commit -qm renumber
gate ab-integration
refused_migration "a renumbering main gave no reason for"

new_case refused
cat >"$dir/during-check" <<'SH'
cd "$CASE_DIR/other"
echo late >late.txt
git add late.txt
git commit -qm late
git push -q origin ab-integration
git rev-parse HEAD >"$CASE_DIR/late"
SH
gate ab-integration
expect "a refused push fails" failed
expect "it says so" says "push.*refused"
expect "the other merge stays: no force" tip_is "$(cat "$dir/late")"
expect "the turn is free after a refused push" turn_free

# What was checked must be what is pushed, though the check runs for minutes.
new_case edited
before="$(tip)"
echo 'echo fix >"$CASE_DIR/work/work.txt"' >"$dir/during-check"
gate ab-integration
expect "an edit made during the check fails" failed
expect "it says so" says "changed during the check"
expect "nothing is pushed after an edit" tip_is "$before"

new_case committed
echo 'cd "$CASE_DIR/work" && git commit -q --allow-empty -m fix' >"$dir/during-check"
gate ab-integration
expect "a commit made during the check fails" failed
expect "it says so" says "changed during the check"

new_case edited-while-waiting
hold_turn
gate ab-integration &
gate_run=$!
within 10 says "waiting for its turn"
echo draft >"$dir/work/draft.txt"
touch "$dir/go"
wait "$gate_run" "$holder"
holder=""
expect "an edit made while it waited is refused" says "uncommitted"
expect "before any check" not_checked

# CHECK_MAX_RUNS=2 lets two checks run together, never two gates.
new_case two-gates
export CHECK_MAX_RUNS=2
git clone -q "$dir/work" "$dir/work2"
git -C "$dir/work2" remote set-url origin "$dir/origin.git"
commit "$dir/work2" work2.txt second
echo 'until [[ -e "$CASE_DIR/go" ]]; do sleep 0.1; done' >"$dir/during-check"
"$dir/work/scripts/merge-gate.sh" ab-integration >"$dir/first" 2>&1 &
first=$!
within 10 test -e "$dir/checked"
"$dir/work2/scripts/merge-gate.sh" ab-integration >"$dir/out" 2>&1 &
second=$!
expect "a second gate waits for the first" within 5 says "waiting for its turn"
touch "$dir/go"
wait "$first" "$second" || true
expect "and both merges land" on_tip work2.txt
export CHECK_MAX_RUNS=1

new_case unrelated
git -C "$dir/other" checkout -q --orphan ab-unrelated
git -C "$dir/other" commit -qm unrelated
git -C "$dir/other" push -q origin ab-unrelated
gate ab-unrelated
expect "a merge git can't start fails" failed
expect "it says so" says "could not merge"

new_case refusals
before="$(tip main)"
for name in main refs/heads/main origin/main; do
  gate "$name"
  expect "it refuses $name" failed
done
expect "main has not moved" test "$(tip main)" == "$before"
gate
expect "it needs a branch" failed
gate ab-no-such-branch
expect "it refuses a branch origin doesn't have" failed
expect "and doesn't create it" test -z "$(git -C "$dir/origin.git" branch --list ab-no-such-branch)"
echo draft >"$dir/work/draft.txt"
before="$(tip)"
gate ab-integration
expect "it refuses a worktree with uncommitted changes" failed
expect "it says so" says "uncommitted"
expect "nothing was checked in any of these" not_checked
expect "or pushed" tip_is "$before"
expect "the turn is free after a refusal" turn_free

if ((failures > 0)); then
  echo "merge-gate-test: $failures failed" >&2
  exit 1
fi
echo "merge-gate-test: all passed"
