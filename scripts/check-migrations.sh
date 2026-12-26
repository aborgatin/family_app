#!/usr/bin/env bash
# Migration guard (CODING_STANDARDS S5): Flyway migrations merged to `main` are append-only.
# Compares the working tree (committed or not, untracked files included) with a base commit and
# fails when
#   - a versioned migration that exists on the base was changed, deleted or renamed, or
#   - a new versioned migration's version is not higher than the highest version on the base.
# With <main> named, the base is an integration branch, and a migration on it that isn't on <main>
# yet has run nowhere but on dev databases. Once <main> has a version as high as one of those, they
# may be renumbered: the same text and description, higher versions, their order kept. And <main>'s own
# new migrations may come in below them.
# Repeatable migrations (R__*.sql) are not checked. It also warns, without failing, when a new
# migration's version is new on another fetched branch (origin/*) too: whichever merges second must
# renumber, and a dev database that ran the other file needs `scripts/dev.sh --fresh-db`. Runs in
# CI (job `migrations`) and locally, from any directory inside the repo:
#
#   scripts/check-migrations.sh            # against origin/main (run `git fetch` first)
#   scripts/check-migrations.sh <commit>   # against any commit, branch or tag
#   scripts/check-migrations.sh <integration branch> <main>   # merge-gate.sh runs this
#
# Self-test: scripts/check-migrations-test.sh
set -euo pipefail

base="${1:-origin/main}"
main="${2:-}"
dir=backend/src/main/resources/db/migration

cd "$(git rev-parse --show-toplevel)"
for ref in "$base" ${main:+"$main"}; do
  git rev-parse --verify -q "$ref^{commit}" >/dev/null && continue
  echo "check-migrations: unknown base '$ref' (try: git fetch origin main)" >&2
  exit 2
done
merge_base="$(git merge-base "$base" HEAD)"

# Prints the Flyway version of a versioned migration file name (V2_1__x.sql → 2_1), or nothing.
version_of() {
  sed -nE 's/^V([0-9]+([._][0-9]+)*)__.*\.sql$/\1/p' <<<"$(basename "$1")"
}

# Exit 0 when version $1 > $2. Parts split on `.` or `_` compare numerically; missing parts are 0.
version_gt() {
  awk -v a="$1" -v b="$2" 'BEGIN {
    na = split(a, x, /[._]/); nb = split(b, y, /[._]/); n = na > nb ? na : nb
    for (i = 1; i <= n; i++) { p = x[i] + 0; q = y[i] + 0; if (p != q) exit !(p > q) }
    exit 1
  }'
}

# Prints the highest migration version on commit $1, or nothing.
highest_on() {
  local f v top=""
  while IFS= read -r f; do
    v="$(version_of "$f")"
    [[ -n "$v" ]] || continue
    if [[ -z "$top" ]] || version_gt "$v" "$top"; then top="$v"; fi
  done < <(git ls-tree --name-only "$1" -- "$dir/")
  echo "$top"
}

errors=0
error() {
  echo "check-migrations: $*" >&2
  errors=$((errors + 1))
}

on_main() { [[ -n "$main" ]] && git cat-file -e "$main:$1" 2>/dev/null; }
base_files="$(git ls-tree --name-only "$base" -- "$dir/")"

# Whether <main> has a version as high as one of the integration branch's own.
overtaken=false
if [[ -n "$main" ]]; then
  main_highest="$(highest_on "$main")"
  for f in $base_files; do
    v="$(version_of "$f")"
    [[ -n "$v" && -n "$main_highest" ]] || continue
    on_main "$f" || version_gt "$v" "$main_highest" || overtaken=true
  done
fi

# Prints the file that $1, a migration of the integration branch, was renumbered to, or nothing.
renumbered_to() {
  local to
  $overtaken && ! on_main "$1" || return 0
  for to in "$dir"/V*__"${1#*__}"; do
    [[ -f "$to" ]] && ! grep -qxF "$to" <<<"$base_files" || continue
    version_gt "$(version_of "$to")" "$(version_of "$1")" || continue
    [[ "$(git rev-parse "$base:$1")" == "$(git hash-object "$to")" ]] || continue
    echo "$to"
    return 0
  done
}

# Prints the renumbered migration that $1 repeats, or nothing.
copy_of_renumbered() {
  local other
  while IFS= read -r other; do
    [[ -n "$other" && "${other#*__}" == "${1#*__}" ]] && cmp -s "$other" "$1" || continue
    echo "$other"
    return 0
  done <<<"$renumbered"
}

highest=""
highest_file=""
renumbered="" # the new files
own=""        # "<version on the base> <version now>" of each migration of the integration branch
for f in $base_files; do
  v="$(version_of "$f")"
  [[ -n "$v" ]] || continue
  now="$f"
  if [[ -f "$f" ]]; then
    if [[ "$(git rev-parse "$base:$f")" != "$(git hash-object "$f")" ]]; then
      error "$f is merged to $base and was changed. Revert it and add a new migration instead."
    fi
  elif git cat-file -e "$merge_base:$f" 2>/dev/null; then
    now="$(renumbered_to "$f")"
    if [[ -n "$now" ]]; then
      renumbered+="$now"$'\n'
    else
      now="$f"
      error "$f is merged to $base and was deleted or renamed. Restore it and add a new migration instead."
    fi
  fi
  now_v="$(version_of "$now")"
  if [[ -n "$main" ]] && ! on_main "$f"; then own+="$v $now_v"$'\n'; fi
  if [[ -z "$highest" ]] || version_gt "$now_v" "$highest"; then
    highest="$now_v"
    highest_file="$now"
  fi
done

if [[ -n "$renumbered" ]]; then
  while read -r v now_v; do
    while read -r other other_now; do
      [[ -n "$v" && -n "$other" ]] && version_gt "$other" "$v" && ! version_gt "$other_now" "$now_v" || continue
      error "renumbering puts version $v of $base ($now_v now) after its version $other ($other_now now). Keep their order: renumber the later ones too."
    done <<<"$own"
  done <<<"$own"
fi

if [[ -d "$dir" ]]; then
  for f in "$dir"/V*.sql; do
    [[ -e "$f" ]] || continue
    grep -qxF "$f" <<<"$base_files"$'\n'"$renumbered" && continue
    on_main "$f" && continue # checked against <main>, not here
    v="$(version_of "$f")"
    if [[ -z "$v" ]]; then
      error "$f is not named V<version>__<description>.sql."
    elif [[ -n "$highest" ]] && ! version_gt "$v" "$highest"; then
      error "$f is new, but its version $v is not higher than $highest ($highest_file on $base). Pick a higher version."
    elif [[ -n "$(copy_of_renumbered "$f")" ]]; then
      error "$f is a second copy of $(copy_of_renumbered "$f"), renumbered from $base. Remove one."
    fi
  done
fi

# Prints "<version> <file>" for each versioned migration new on $1 since it left $base.
new_versions_on() {
  local f v
  while IFS= read -r f; do
    v="$(version_of "$f")"
    [[ -n "$v" ]] && echo "$v $f"
  done < <(git diff --name-only --diff-filter=A "$base...$1" -- "$dir/")
}

ours=""
if [[ -d "$dir" ]]; then
  for f in "$dir"/V*.sql; do
    [[ -e "$f" ]] || continue
    grep -qxF "$f" <<<"$base_files" && continue
    v="$(version_of "$f")"
    [[ -n "$v" ]] && ours+="$v $f"$'\n'
  done
fi
if [[ -n "$ours" ]]; then
  while IFS= read -r ref; do
    git merge-base --is-ancestor "$ref" HEAD && continue # already in this branch
    git merge-base --is-ancestor "$ref" "$base" && continue
    while read -r v f; do
      while read -r ov of; do
        [[ "$ov" == "$v" && "$of" != "$f" ]] || continue
        echo "check-migrations: warning: version $v of $f is also new on ${ref#refs/remotes/}" \
          "($(basename "$of")). Whichever merges second renumbers." >&2
      done < <(new_versions_on "$ref")
    done <<<"$ours"
  done < <(git for-each-ref --format='%(refname)' refs/remotes/origin/ | grep -v '/HEAD$' || true)
fi

if ((errors)); then
  echo "check-migrations: $errors problem(s); see CODING_STANDARDS.md S5." >&2
  exit 1
fi
echo "check-migrations: OK (highest version on $base: ${highest:-none})"
