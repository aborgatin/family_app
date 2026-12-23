#!/usr/bin/env bash
# Runs every local check in one command, from any directory:
#
#   scripts/check.sh               # guards, web checks, backend build + tests, web tests + build,
#                                  # the update flow in a real browser, the downloader's tests
#   scripts/check.sh --keep-going  # after a failed step, run the later ones anyway
#   scripts/check.sh --changed     # skips the web, backend, update-flow or downloader steps CI would
#   scripts/check.sh --image       # also builds the Docker image and runs scripts/image-smoke-test.sh
#   scripts/check.sh --stack       # --image, then also the deploy stack and backup/restore tests
#
# Steps, cheapest first so a slip fails in seconds, not after the backend build:
#   1. guards, each after its self-test: scripts/check-migrations.sh against origin/main,
#      check-error-codes.sh (I3, the mcp registry), check-ci-filters.sh (files a job reads from the
#      other folder), check-shell.sh (pipes under pipefail),
#      check-doc-index.sh (doc indexes), check-doc-width.sh (100-column docs), check-screens.sh (real
#      clicks), and the screenshot-test.sh, dev-test.sh, check-queue.sh, changed-parts.sh, time limit,
#      with-toolchain.sh, lib-source.sh and .claude/hooks/no-pattern-kill.sh and behind-main.sh self-tests;
#   2. web `npm ci` (only when node_modules is missing or stale), the repeat-test.sh self-test,
#      `format:check`, `lint`, `typecheck`;
#   3. backend `./gradlew spotlessCheck`, then `build` (Error Prone, the tests);
#   4. web `test`, `build`, then scripts/update-flow-test.sh (needs Google Chrome);
#   5. scripts/downloader-test.sh: the downloader's image and its tests in it;
#   6. with --image or --stack: `docker build`, the image smoke test; with --stack the deploy stack
#      test (Compose + Caddy over HTTPS) and the backup/restore test, on an image tagged for this
#      worktree.
# Formatting is checked, not applied, as CI does: an unformatted file fails its step, which names
# the command that formats it (scripts/quick-check.sh --fix runs both). It ends with a summary of
# every step: passed, failed, or skipped after a failure (unless --keep-going).
#
# --changed compares the branch (uncommitted files too) with origin/main, using the path filters of
# ci.yml (scripts/lib/changed-parts.sh): the guards always run, a part that is not needed shows as
# n/a. A branch that needs no part needs no Docker and doesn't queue.
#
# One run per worktree: check.sh holds .check.lock at the repo root while it runs. A second check.sh
# in the same worktree waits for it; a `gradlew test` there fails at once, naming it (the lock in
# backend/build.gradle.kts). A lock whose process is gone is taken over.
#
# One check's heavy steps at a time on this computer: from the web steps on, check.sh waits for its
# turn (scripts/lib/check-queue.sh), saying every minute which worktree it waits for; the guards run
# at once. CHECK_MAX_RUNS=2 lets two run together. Only full checks queue, not a `gradlew test`.
#
# A time limit: CHECK_TIME_LIMIT minutes (default 20) from its turn in the queue (from its start for
# a run that doesn't queue). A step still running then is stopped, with all it started
# (scripts/lib/time-limit.sh), and fails, as do the steps after it. A full run takes about 10
# minutes, so one past the limit hangs or the computer is short of memory: see what the stopped step
# printed last, rather than rerunning it at once.
#
# Other worktrees' backend tests share this Docker: before the backend step check.sh warns when
# CHECK_WARN_TEST_RUNS (default 2) or more other test runs have PostgreSQL containers up, as a
# backend test may then fail from load, not from this tree. Rerun just the failed class
# (`../scripts/with-toolchain.sh ./gradlew test --tests '*ThatTest'` from backend/) before
# concluding anything.
#
# Needs Docker running (backend tests use Testcontainers, the downloader's run in its image), JDK 21 and Node 22+ (found as
# scripts/with-toolchain.sh finds them). CI runs the same checks as separate jobs
# (.github/workflows/ci.yml).
set -euo pipefail

usage() {
  echo "usage: $0 [--keep-going] [--changed] [--image | --stack]" >&2
  exit 2
}
image=false
stack=false
keep_going=false
changed=false
for arg in "$@"; do
  case "$arg" in
    --image) image=true ;;
    --stack) image=true stack=true ;;
    --keep-going) keep_going=true ;;
    --changed) changed=true ;;
    *) usage ;;
  esac
done

root="$(cd "$(dirname "$0")/.." && pwd)"

die() {
  echo "check.sh: $*" >&2
  exit 1
}

# --- what to run ----------------------------------------------------------------------------------
run_backend=true
run_web=true
run_update_flow=true
run_downloader=true
if $changed; then
  source "$root/scripts/lib/changed-parts.sh"
  files="$(changed_files "$root")" || die "--changed: no merge base with origin/main (git fetch origin main)."
  ci="$root/.github/workflows/ci.yml"
  part_changed "$ci" backend "$files" || run_backend=false
  part_changed "$ci" web "$files" || run_web=false
  part_changed "$ci" update_flow "$files" || run_update_flow=false
  part_changed "$ci" downloader "$files" || run_downloader=false
fi

# --- preconditions: fail before spending minutes on a build ---------------------------------------
{ ! $run_backend && ! $run_downloader && ! $image; } || docker info >/dev/null 2>&1 ||
  die "Docker is not running (backend and downloader tests and --image need it). Start Docker Desktop / the daemon and retry."

source "$root/scripts/lib/toolchain.sh"
use_node22 || die "Node 22+ not found on PATH or in /opt/homebrew/opt/node@22/bin (brew install node@22)."
use_jdk21 || die "JDK 21 not found: set JAVA_HOME or brew install openjdk@21."
! $run_update_flow || has_chrome || die "Google Chrome not found (the update-flow test runs in it)."
source "$root/scripts/lib/check-queue.sh"
source "$root/scripts/lib/time-limit.sh"
time_limit="${CHECK_TIME_LIMIT:-20}"
[[ "$time_limit" =~ ^[0-9]+$ ]] || die "CHECK_TIME_LIMIT must be whole minutes (got '$time_limit')."
deadline=$(($(date +%s) + time_limit * 60))

# --- one run per worktree -------------------------------------------------------------------------
lock="$root/.check.lock"
token="check-$$-$RANDOM"
export FAMILY_APP_CHECK_TOKEN="$token" # lets this run's own `gradlew test` through the lock
held=false
release() { if $held && grep -qx "token=$token" "$lock/owner" 2>/dev/null; then rm -rf "$lock"; fi; }
waiting=false
until mkdir "$lock" 2>/dev/null; do
  owner="$(cat "$lock/owner" 2>/dev/null || true)"
  pid="$(sed -n 's/^pid=//p' <<<"$owner")"
  if [[ -n "$pid" ]] && ! kill -0 "$pid" 2>/dev/null; then
    rm -rf "$lock" # stale: its process is gone
    continue
  fi
  if [[ -n "$pid" ]] && ! $waiting; then
    echo "check.sh: waiting for $(sed -n 's/^by=//p' <<<"$owner") (pid $pid, since" \
      "$(sed -n 's/^started=//p' <<<"$owner")) to finish in this worktree; Ctrl-C to give up." >&2
    waiting=true
  fi
  sleep 2
done
held=true
printf 'pid=%s\nby=scripts/check.sh\nstarted=%s\ntoken=%s\n' "$$" "$(date +%Y-%m-%dT%H:%M:%S)" "$token" \
  >"$lock/owner"

# --- steps ----------------------------------------------------------------------------------------
names=()
results=()
hints=()
failed=false
finished=false

summary() {
  leave_check_queue
  release
  ((${#names[@]} > 0)) || return 0
  echo
  echo "=== summary"
  local i
  for i in "${!names[@]}"; do
    printf "  %-7s %s\n" "${results[$i]:-stopped}" "${names[$i]}"
  done
  if $failed; then
    for i in "${!names[@]}"; do
      [[ "${results[$i]:-}" == failed && -n "${hints[$i]}" ]] && echo "check.sh: ${names[$i]}: ${hints[$i]}" >&2
    done
    echo "check.sh: FAILED" >&2
  elif $finished; then
    echo "check.sh: all checks passed"
  else
    echo "check.sh: stopped before the last step" >&2
  fi
}
trap summary EXIT
trap 'exit 130' INT TERM

# step <name> <hint on failure, or ""> <command...>: runs the command with errexit in a subshell,
# within what is left of the time limit; after a failure the later steps are skipped, unless
# --keep-going.
step() {
  local name="$1" hint="$2" status=0 left
  shift 2
  names+=("$name")
  if $failed && ! $keep_going; then
    hints+=("$hint")
    results+=(skipped)
    return 0
  fi
  echo
  echo "=== $name"
  left=$((deadline - $(date +%s)))
  ((left > 0)) || left=1
  set +e
  run_with_time_limit "$left" "$@"
  status=$?
  set -e
  if ((status == 124)); then
    hint="stopped at CHECK_TIME_LIMIT ($time_limit min): a full run takes about 10, so something hangs or the computer is short of memory; see what it printed last"
  fi
  hints+=("$hint")
  if ((status == 0)); then
    results+=(passed)
  else
    results+=(failed)
    failed=true
  fi
}

# not_needed <name>: a part --changed leaves out, for the summary.
not_needed() {
  names+=("$1: nothing it reads changed")
  hints+=("")
  results+=(n/a)
}

# self_test <script>: runs a guard's self-test, printing only its failures.
self_test() { "$root/$1" | { grep -v '^ok ' || true; }; }

guard_migrations() { cd "$root" && scripts/check-migrations.sh; }
guard_error_codes() { self_test scripts/check-error-codes-test.sh && "$root/scripts/check-error-codes.sh"; }
guard_ci_filters() { self_test scripts/check-ci-filters-test.sh && "$root/scripts/check-ci-filters.sh"; }
guard_shell() {
  self_test scripts/check-shell-test.sh
  "$root/scripts/check-shell.sh"
  self_test .claude/hooks/no-pattern-kill-test.sh
  self_test .claude/hooks/behind-main-test.sh
}
guard_doc_index() { self_test scripts/check-doc-index-test.sh && "$root/scripts/check-doc-index.sh"; }
guard_doc_width() { self_test scripts/check-doc-width-test.sh && "$root/scripts/check-doc-width.sh"; }
guard_screens() { self_test scripts/check-screens-test.sh && "$root/scripts/check-screens.sh"; }

web() { cd "$root/web" && "$@"; }
backend() { cd "$root/backend" && "$@"; }

# Other test runs with PostgreSQL containers on this Docker (by their Testcontainers session).
warn_busy_docker() {
  local runs
  runs="$(docker ps --filter label=org.testcontainers.sessionId \
    --format '{{.Image}}	{{.Label "org.testcontainers.sessionId"}}' |
    awk -F'\t' '$1 ~ /^postgres/ { print $2 }' | sort -u | awk 'END { print NR }')"
  if ((runs >= ${CHECK_WARN_TEST_RUNS:-2})); then
    echo "check.sh: warning: $runs other backend test runs have PostgreSQL containers up on this" \
      "Docker; a backend test may fail from load, not from this tree. Rerun just a failed class" \
      "before concluding anything." >&2
  fi
}

step "migration guard" "" guard_migrations
step "error-code guard" "" guard_error_codes
step "CI filter guard" "" guard_ci_filters
step "shell guard" "" guard_shell
step "doc index guard" "" guard_doc_index
step "doc width guard" "" guard_doc_width
step "screenshot guard (real clicks)" "" guard_screens
step "screenshot script self-test (dates, gallery, layout)" "" "$root/scripts/screenshot-test.sh"
step "dev.sh new-migration gate self-test" "" self_test scripts/dev-test.sh
step "check queue self-test" "" self_test scripts/check-queue-test.sh
step "changed parts self-test" "" self_test scripts/changed-parts-test.sh
step "time limit self-test" "" self_test scripts/with-time-limit-test.sh
step "toolchain wrapper self-test" "" self_test scripts/with-toolchain-test.sh
step "lib-source.sh self-test" "" self_test scripts/lib-source-test.sh

# The heavy steps start here. After a failed guard they are skipped, so there is nothing to wait for.
if { $run_web || $run_backend || $run_update_flow || $run_downloader || $image; } && { ! $failed || $keep_going; }; then
  enter_check_queue "$root"
  deadline=$(($(date +%s) + time_limit * 60)) # the limit counts from the turn, not the wait
fi

if $run_web; then
  if modules_stale "$root/web"; then
    step "web: npm ci" "" web npm ci
  fi
  step "repeat-test.sh self-test" "" self_test scripts/repeat-test-test.sh
  step "web: format:check" "format with: cd web && npm run format" web npm run format:check
  step "web: lint" "" web npm run lint
  step "web: typecheck" "" web npm run typecheck
else
  not_needed "web"
fi

if $run_backend; then
  warn_busy_docker
  step "backend: spotlessCheck" "format with: cd backend && ../scripts/with-toolchain.sh ./gradlew spotlessApply" \
    backend ./gradlew spotlessCheck
  step "backend: build (Error Prone, tests)" \
    "a test that fails here but passes alone may be load from other worktrees: rerun it with --tests" \
    backend ./gradlew build
else
  not_needed "backend"
fi

if $run_web; then
  step "web: test" "" web npm run test
  step "web: build" "" web npm run build
fi

if $run_update_flow; then
  step "update flow in a real browser" "" "$root/scripts/update-flow-test.sh"
else
  not_needed "update flow"
fi

if $run_downloader; then
  # An image per worktree here too.
  step "downloader: image, tests" "" env \
    DOWNLOADER_IMAGE="family-downloader:check-$(basename "$root" | tr '[:upper:]' '[:lower:]' | tr -c 'a-z0-9_.\n-' '-')" \
    "$root/scripts/downloader-test.sh"
else
  not_needed "downloader"
fi

if $image; then
  # One tag per worktree, so two worktrees' runs don't replace each other's image.
  tag="check-$(basename "$root" | tr '[:upper:]' '[:lower:]' | tr -c 'a-z0-9_.\n-' '-')"
  ref="ghcr.io/aborgatin/family_app:$tag"
  step "image: docker build" "" docker build -t "$ref" "$root"
  step "image: smoke test" "" "$root/scripts/image-smoke-test.sh" "$ref"
  if $stack; then
    step "image: deploy stack test (Compose + Caddy over HTTPS)" "" "$root/scripts/deploy-stack-test.sh" "$tag"
    step "image: backup/restore test (SFTP targets, Documents in MinIO)" "" \
      "$root/scripts/backup-restore-test.sh" "$tag"
  fi
fi

finished=true
if $failed; then exit 1; fi
