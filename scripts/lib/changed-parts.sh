# What a branch changed and which CI jobs that touches, sourced by check.sh for --changed. The path
# filters are read from the `changes` job of .github/workflows/ci.yml, their only copy, so a local
# run skips what CI skips. Fails open, as CI does: a filter it can't find or read counts as changed.
# Self-test: scripts/changed-parts-test.sh

# changed_files <repo>: every file that differs from the merge base with origin/main, one per line:
# committed, uncommitted and untracked, both names of a move. Non-zero when there is no merge base.
changed_files() {
  local base
  base="$(git -C "$1" merge-base origin/main HEAD 2>/dev/null)" || return 1
  {
    git -C "$1" -c core.quotePath=false diff --name-only --no-renames "$base" &&
      git -C "$1" -c core.quotePath=false ls-files --others --exclude-standard
  } | sort -u
}

# filter_patterns <ci.yml> <filter>: the filter's patterns, one per line; `*alias` as written.
filter_patterns() {
  awk -v name="$2" '
    /^ *filters: \|/ { match($0, /^ */); depth = RLENGTH; inside = 1; next }
    !inside || /^ *(#|$)/ { next }
    { match($0, /^ */); if (RLENGTH <= depth) { inside = 0; next } }
    /^ *[a-z_-]+:/ { key = $1; sub(/:$/, "", key); next }
    key == name && $1 == "-" { print $2 }
  ' "$1"
}

# part_changed <ci.yml> <filter> <files, one per line>: whether a file matches the filter.
part_changed() {
  local patterns pattern file
  patterns="$(filter_patterns "$1" "$2")"
  [[ -n "$patterns" ]] || return 0
  while IFS= read -r pattern; do
    case "$pattern" in
      \**) # a YAML alias (`*workflow`) of the filter with that name
        if part_changed "$1" "${pattern#\*}" "$3"; then return 0; fi
        continue
        ;;
      [!a-zA-Z0-9.]*) return 0 ;; # quoted or negated: not read here
    esac
    while IFS= read -r file; do
      # shellcheck disable=SC2053 # a glob on purpose; its * also matches /, so never less than CI
      [[ "$file" == $pattern ]] && return 0
    done <<<"$3"
  done <<<"$patterns"
  return 1
}
