#!/usr/bin/env bash
# Self-test for scripts/check-migrations.sh. Builds throwaway git repos in a temp directory, so it
# needs nothing but git and bash and never touches this checkout. Run from anywhere:
#
#   scripts/check-migrations-test.sh
set -euo pipefail

guard="$(cd "$(dirname "$0")" && pwd)/check-migrations.sh"
dir=backend/src/main/resources/db/migration
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failures=0

# A fresh repo whose `main` holds V1, V2 and V2_1; HEAD is the branch `feature` off it.
new_repo() {
  local repo="$tmp/$1"
  git init -q -b main "$repo"
  cd "$repo"
  git config user.email test@example.com
  git config user.name test
  mkdir -p "$dir"
  echo "create table a (id int);" >"$dir/V1__a.sql"
  echo "create table b (id int);" >"$dir/V2__b.sql"
  echo "create table c (id int);" >"$dir/V2_1__c.sql"
  git add . && git commit -qm main
  git checkout -qb feature
}

# expect pass|fail <name> [<base> [<main>]]: runs the guard in the current repo, against `main` when
# no base is given
expect() {
  local want="$1" name="$2" out status=0
  shift 2
  (($#)) || set -- main
  out="$("$guard" "$@" 2>&1)" || status=$?
  if { [[ "$want" == pass ]] && ((status == 0)); } || { [[ "$want" == fail ]] && ((status != 0)); }; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected $want, exit $status"
    sed 's/^/     | /' <<<"$out"
    failures=$((failures + 1))
  fi
}

new_repo clean
expect pass "clean branch"

new_repo added
echo "create table d (id int);" >"$dir/V3__d.sql"
git add . && git commit -qm d
expect pass "new migration with a higher version (committed)"

new_repo untracked
echo "create table d (id int);" >"$dir/V3__d.sql"
expect pass "new migration with a higher version (untracked)"

new_repo changed
echo "-- tweak" >>"$dir/V2__b.sql"
git commit -qam tweak
expect fail "changed migration (committed)"

new_repo changed-uncommitted
echo "-- tweak" >>"$dir/V1__a.sql"
expect fail "changed migration (uncommitted)"

new_repo deleted
git rm -q "$dir/V2_1__c.sql" && git commit -qm rm
expect fail "deleted migration"

new_repo renamed
git mv "$dir/V2__b.sql" "$dir/V2__bb.sql" && git commit -qm mv
expect fail "renamed migration"

new_repo taken
echo "create table d (id int);" >"$dir/V2__d.sql"
expect fail "new migration reusing a version"

new_repo lower
echo "create table d (id int);" >"$dir/V2_0_5__d.sql"
expect fail "new migration below the highest version (V2_0_5 < V2_1)"

new_repo numeric
echo "create table d (id int);" >"$dir/V10__d.sql"
expect pass "versions compare numerically (V10 > V2_1)"

# expect_warning yes|no <name>: the guard passes, and warns about another branch's version or not.
expect_warning() {
  local want="$1" name="$2" out status=0
  out="$("$guard" main 2>&1)" || status=$?
  local warned=no
  grep -q "warning: version" <<<"$out" && warned=yes
  if ((status == 0)) && [[ "$warned" == "$want" ]]; then
    echo "ok   $name"
  else
    echo "FAIL $name: expected pass with warning=$want, exit $status, warning=$warned"
    sed 's/^/     | /' <<<"$out"
    failures=$((failures + 1))
  fi
}

# Another branch, off main, adds $1 as a fetched origin/other.
other_branch() {
  git checkout -qb other main
  echo "create table x (id int);" >"$dir/$1"
  git add . && git commit -qm other
  git update-ref refs/remotes/origin/other other
  git checkout -q feature
}

new_repo collide
other_branch V3__x.sql
echo "create table d (id int);" >"$dir/V3__d.sql"
expect_warning yes "same new version on another fetched branch"

new_repo no-collide
other_branch V4__x.sql
echo "create table d (id int);" >"$dir/V3__d.sql"
expect_warning no "another branch's new version is different"

new_repo merged-in
other_branch V3__x.sql
git merge -q --no-edit other
expect_warning no "the other branch is already merged into this one"

new_repo stale
git checkout -q main
echo "create table d (id int);" >"$dir/V3__d.sql"
git add . && git commit -qm "main moves on"
git checkout -q feature
expect pass "branch behind main (main's new migration is not 'deleted')"
echo "create table e (id int);" >"$dir/V3__e.sql"
expect fail "branch behind main takes a version main already used"

new_repo repeatable
echo "create view v as select 1;" >"$dir/R__v.sql"
git add . && git commit -qm r
echo "create view v as select 2;" >"$dir/R__v.sql"
expect pass "repeatable migrations are ignored"

# An integration branch with migrations of its own, V3 and V4; main has gone on with the versions
# given; HEAD, a ticket's branch off the integration branch, has main merged in.
new_run() { # new_run <repo> [<main's new file>]...
  local f
  new_repo "$1"
  shift
  echo "create table ours3 (id int);" >"$dir/V3__ours3.sql"
  echo "create table ours4 (id int);" >"$dir/V4__ours4.sql"
  git add . && git commit -qm ours
  git branch integration
  git checkout -q main
  for f in "$@"; do
    echo "create table $f (id int);" >"$dir/$f"
    git add . && git commit -qm "$f"
  done
  git checkout -q feature
  git merge -q --no-edit main
}
renumber() { git mv "$dir/$1" "$dir/$2"; }
renumber_both() {
  renumber V4__ours4.sql V5__ours4.sql
  renumber V3__ours3.sql V4__ours3.sql
}

new_run taken-by-main V3__theirs.sql
expect fail "main took a version of the integration branch: against main" main
renumber_both
expect pass "renumbered above main's: against main" main
expect pass "renumbered above main's: against the integration branch" integration main
expect fail "a renumbering needs main named" integration
echo "create table ticket (id int);" >"$dir/V6__ticket.sql"
expect pass "with a new migration above the renumbered ones" integration main
mv "$dir/V6__ticket.sql" "$dir/V5__ticket.sql"
expect fail "with a new migration on a renumbered one's new version" integration main

new_run overtaken-by-main V7__theirs.sql
renumber V3__ours3.sql V8__ours3.sql
renumber V4__ours4.sql V9__ours4.sql
expect pass "main went past the versions without taking them" integration main

new_run renumbered-twice V3__theirs.sql
renumber_both
cp "$dir/V4__ours3.sql" "$dir/V6__ours3.sql"
expect fail "a migration renumbered into two copies" integration main

new_run out-of-order V3__theirs.sql
renumber V3__ours3.sql V5__ours3.sql
expect fail "a renumbering that changes the order" integration main

new_run renumbered-and-changed V3__theirs.sql
renumber_both
echo "-- tweak" >>"$dir/V4__ours3.sql"
expect fail "a renumbered migration that changed too" integration main

new_run renumbered-and-renamed V3__theirs.sql
renumber_both
renumber V4__ours3.sql V4__better.sql
expect fail "a renumbered migration with another name" integration main

new_run dropped V3__theirs.sql
renumber_both
git rm -qf "$dir/V5__ours4.sql"
expect fail "a migration of the integration branch dropped in a renumbering" integration main

new_run changed-on-integration V3__theirs.sql
echo "-- tweak" >>"$dir/V4__ours4.sql"
expect fail "a changed migration of the integration branch" integration main

new_run needless
renumber V4__ours4.sql V5__ours4.sql
expect fail "a renumbering main gave no reason for" integration main

new_run mains-own V3__theirs.sql
renumber_both
renumber V2_1__c.sql V6__c.sql
expect fail "a renumbered migration of main" integration main

new_run main-below V2_5__theirs.sql
expect pass "main's new migration below the integration branch's comes in" integration main

if ((failures)); then
  echo "$failures check(s) failed" >&2
  exit 1
fi
echo "all checks passed"
