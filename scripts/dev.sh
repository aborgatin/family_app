#!/usr/bin/env bash
# Starts the app locally from this checkout in one command, from any directory:
#
#   scripts/dev.sh              # dev PostgreSQL, backend (port 8080) and Vite (port 5173)
#   scripts/dev.sh --fresh-db   # the same, after backing up the dev database and emptying it
#   scripts/dev.sh --allow-new-migrations   # also when this branch adds Flyway migrations
#   scripts/dev.sh --throwaway  # an empty database of its own, on free ports, removed on exit
#   scripts/dev.sh --preview    # the last commit, built and frozen, for a person to try (port 4173)
#
# Starts the `postgres` service of deploy/docker-compose.dev.yml (data kept in its volume), then the
# backend (`./gradlew bootRun` against it; Flyway migrates it to this branch's latest version) and
# Vite (`npm run dev --host`, proxying /api to the backend), with JDK 21 and Node 22 found as
# check.sh finds them. Waits until both answer, prints the local and network URLs and the log
# files, then runs until Ctrl-C (or a kill), which stops the backend and Vite; the database keeps
# running. An agent runs it in the background and reads the URLs from its output.
#
# --fresh-db backs the dev database up first, to a path it prints
# (~/.cache/family-app/dev-db-backups/), then drops everything in it. Restore a backup with:
#
#   docker exec -i "$(docker compose -f deploy/docker-compose.dev.yml ps -q postgres)" \
#     pg_restore -U family -d family --clean --if-exists <backup.dump
#
# New migrations: when this branch has a Flyway migration that isn't on origin/main (compared as
# scripts/check-migrations.sh does, untracked files included), dev.sh refuses to start: the backend
# would apply it to the dev database, which then no longer fits main or any other branch. With
# --allow-new-migrations it backs the dev database up first (as --fresh-db does, to a printed path),
# then starts and applies them. Self-test of this gate: scripts/dev-test.sh
#
# --throwaway runs beside the dev database and any other dev.sh: its own Compose project
# (family-app-throwaway-<pid>) with an empty database on a free port, the backend and Vite on free
# ports too (printed), Document files in a temp folder, and new migrations applied without asking
# (nothing else uses that database). On exit the backend and Vite stop and the project, its volume
# and the files are removed. Not with --fresh-db (it is always empty). Logs:
# ~/.cache/family-app/dev-logs/<project>/.
#
# --preview is what a person tries on a phone while work goes on here: it builds a copy of HEAD in a
# temp folder, so no later edit, commit or branch switch reaches it, and shows the commit in the
# corner of every screen. Uncommitted changes are not in it (it says so). The web app is on port 4173
# and the backend on a free one, so it runs beside a plain dev.sh, on the same dev database. A new
# commit needs a restart. Goes with every other flag. Logs: ~/.cache/family-app/dev-logs/preview/.
#
# COMPOSE_PROJECT_NAME and DEV_DB_PORT (default 5432) select another dev database that is kept:
# COMPOSE_PROJECT_NAME=family-app-try DEV_DB_PORT=55432 scripts/dev.sh --fresh-db
set -euo pipefail

usage() {
  echo "usage: $0 [--fresh-db | --throwaway] [--allow-new-migrations] [--preview]" >&2
  exit 2
}
fresh=false
allow_new=false
throwaway=false
preview=false
for arg in "$@"; do
  case "$arg" in
    --fresh-db) fresh=true ;;
    --allow-new-migrations) allow_new=true ;;
    --throwaway) throwaway=true ;;
    --preview) preview=true ;;
    *) usage ;;
  esac
done
! { $fresh && $throwaway; } || usage

root="$(cd "$(dirname "$0")/.." && pwd)"
compose=(docker compose -f "$root/deploy/docker-compose.dev.yml")
db_port="${DEV_DB_PORT:-5432}"
backend_port=8080
web_port=5173
logs="${XDG_CACHE_HOME:-$HOME/.cache}/family-app/dev-logs"
documents="${XDG_CACHE_HOME:-$HOME/.cache}/family-app/dev-documents"
videos="${XDG_CACHE_HOME:-$HOME/.cache}/family-app/dev-videos"
if $throwaway; then
  project="family-app-throwaway-$$"
  compose+=(-p "$project")
  db_port=0 # Docker picks a free one; read back once the database is up
  logs="$logs/$project"
elif $preview; then
  web_port=4173
  logs="$logs/preview"
fi
# Where the backend and the web app run from: this checkout, or --preview's copy of HEAD.
source_dir="$root"

die() {
  echo "dev.sh: $*" >&2
  exit 1
}

# --- preconditions --------------------------------------------------------------------------------
# New migrations: before anything starts, so a refusal changes nothing.
base=origin/main
migrations=backend/src/main/resources/db/migration
git -C "$root" rev-parse --verify -q "$base^{commit}" >/dev/null ||
  die "can't tell whether this branch adds Flyway migrations: $base is unknown (git fetch origin main)."
on_base="$(git -C "$root" ls-tree --name-only "$base" -- "$migrations/")"
new_migrations=()
for f in "$root/$migrations"/*.sql; do
  [[ -e "$f" ]] || continue
  grep -qxF "$migrations/$(basename "$f")" <<<"$on_base" || new_migrations+=("$(basename "$f")")
done
if ((${#new_migrations[@]})) && ! $allow_new && ! $throwaway; then
  die "this branch has Flyway migrations not on $base: ${new_migrations[*]}. The backend would apply them to the dev database, which then no longer fits main or other branches. Rerun with --allow-new-migrations to back the dev database up first (to a printed path) and apply them."
fi

docker info >/dev/null 2>&1 || die "Docker is not running. Start Docker Desktop / the daemon and retry."
source "$root/scripts/lib/toolchain.sh"
use_node22 || die "Node 22+ not found on PATH or in /opt/homebrew/opt/node@22/bin (brew install node@22)."
use_jdk21 || die "JDK 21 not found: set JAVA_HOME or brew install openjdk@21."
free_port() {
  node -e 'const s = require("net").createServer().listen(0, "127.0.0.1", () => { console.log(s.address().port); s.close(); })'
}
if $throwaway || $preview; then backend_port="$(free_port)"; fi
if $throwaway; then web_port="$(free_port)"; fi
for port in "$backend_port" "$web_port"; do
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    die "port $port is already in use (another dev.sh?): $(lsof -nP -iTCP:"$port" -sTCP:LISTEN | sed -n 2p)"
  fi
done

# --- database -------------------------------------------------------------------------------------
# Each runs in its own process group (job control), so stopping it stops its children too
# (Gradle's JVM, Vite's esbuild).
set -m
pids=()
stop() {
  trap - EXIT INT TERM
  local pid
  for pid in ${pids[@]+"${pids[@]}"}; do kill -TERM -- "-$pid" 2>/dev/null || true; done
  wait 2>/dev/null || true
  [[ "$source_dir" == "$root" ]] || rm -rf "$source_dir"
  if $throwaway; then
    "${compose[@]}" down -v --remove-orphans >/dev/null 2>&1 || true
    rm -rf "$documents" "$videos"
    echo "dev.sh: stopped the backend and Vite, removed the throwaway database $project"
  elif ((${#pids[@]})); then
    echo "dev.sh: stopped the backend and Vite (the dev database keeps running)"
  fi
}
trap stop EXIT
trap 'exit 130' INT TERM

if $throwaway; then
  documents="$(mktemp -d)"
  videos="$(mktemp -d)"
  echo "dev.sh: starting a throwaway database (Compose project $project)"
else
  echo "dev.sh: starting the dev database (port $db_port)"
fi
DEV_DB_PORT="$db_port" "${compose[@]}" up -d --wait postgres >/dev/null
container="$("${compose[@]}" ps -q postgres)"
[[ -n "$container" ]] || die "the dev database container did not start"
if $throwaway; then
  db_port="$("${compose[@]}" port postgres 5432 | sed 's/.*://')"
  echo "dev.sh: the throwaway database listens on port $db_port"
fi

psql_in_db() {
  docker exec -i "$container" sh -c 'exec psql -v ON_ERROR_STOP=1 -q -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' psql "$@"
}

# Backs the dev database up to a new file and prints its path.
backup_db() {
  local backups="${XDG_CACHE_HOME:-$HOME/.cache}/family-app/dev-db-backups" backup
  mkdir -p "$backups"
  backup="$backups/dev-$(date +%Y%m%d-%H%M%S).dump"
  docker exec "$container" sh -c 'exec pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' >"$backup" ||
    die "backup failed; nothing was changed in the dev database"
  echo "dev.sh: backed up the dev database to $backup"
}

if $fresh || { ((${#new_migrations[@]})) && ! $throwaway; }; then
  backup_db
fi
if $fresh; then
  psql_in_db -c 'DROP SCHEMA public CASCADE; CREATE SCHEMA public;'
  echo "dev.sh: emptied the dev database (the backend recreates it on start)"
fi
if ((${#new_migrations[@]})); then
  echo "dev.sh: the backend will apply this branch's new migrations: ${new_migrations[*]}"
fi

# --- backend and Vite -----------------------------------------------------------------------------
mkdir -p "$logs"
backend_log="$logs/backend.log"
web_log="$logs/web.log"

if modules_stale "$root/web"; then
  echo "dev.sh: npm ci in web/"
  (cd "$root/web" && npm ci --silent)
fi

if $preview; then
  commit="$(git -C "$root" rev-parse --short HEAD)"
  [[ -z "$(git -C "$root" status --porcelain)" ]] ||
    echo "dev.sh: uncommitted changes are not in the preview, only commit $commit"
  source_dir="$(mktemp -d)"
  git -C "$root" archive HEAD backend web | tar -x -C "$source_dir"
  # A copy, not a link (a clone on APFS, so quick): an npm ci here must not reach the preview.
  cp -cR "$root/web/node_modules" "$source_dir/web/" 2>/dev/null ||
    { rm -rf "$source_dir/web/node_modules" && cp -R "$root/web/node_modules" "$source_dir/web/"; }
  echo "dev.sh: building the web app of commit $commit (log: $web_log)"
  (cd "$source_dir/web" && PREVIEW_COMMIT="$commit" npm run build) >"$web_log" 2>&1 ||
    { tail -n 30 "$web_log" >&2; die "the web build failed (log: $web_log)"; }
fi

echo "dev.sh: starting the backend (log: $backend_log)"
# The local-only keys the app requires (VAPID, Document encryption).
set -a
# shellcheck source=lib/dev-secrets.env
source "$root/scripts/lib/dev-secrets.env"
set +a
# Cookies without Secure: over plain http (Safari, a phone on the network URL) a browser drops
# Secure ones, and login fails with «Сессия устарела».
# Assistants (spec #167): the profile `dev` lets MCP Inspector register, and the OAuth issuer is
# Vite's address, which proxies /oauth2, /.well-known and /mcp to the backend.
# Document files and Links' videos go to folders next to the dev database's backups, shared by every
# checkout as the dev database is (production stores them in R2); a throwaway run's go to temp folders.
(cd "$source_dir/backend" &&
  DATASOURCE_URL="jdbc:postgresql://localhost:$db_port/family" \
    DATASOURCE_USERNAME=family DATASOURCE_PASSWORD=family DOCUMENTS_FOLDER="$documents" \
    VIDEOS_FOLDER="$videos" \
    COOKIES_SECURE=false SPRING_PROFILES_ACTIVE=dev ASSISTANTS_ISSUER="http://localhost:$web_port" \
    SERVER_PORT="$backend_port" \
    exec ./gradlew bootRun --console=plain) >"$backend_log" 2>&1 &
pids+=($!)
backend_pid=$!

echo "dev.sh: starting Vite (log: $web_log)"
$preview || : >"$web_log"
web_script=dev
if $preview; then web_script=preview; fi
(cd "$source_dir/web" && BACKEND_URL="http://localhost:$backend_port" exec npm run "$web_script" -- --host --port "$web_port" --strictPort) >>"$web_log" 2>&1 &
pids+=($!)
web_pid=$!

# --- wait until both answer -----------------------------------------------------------------------
answers() { curl -fsS -o /dev/null --max-time 2 "$1" 2>/dev/null; }
deadline=$((SECONDS + 300))
until answers "http://localhost:$backend_port/actuator/health" && answers "http://localhost:$web_port/"; do
  kill -0 "$backend_pid" 2>/dev/null || { tail -n 30 "$backend_log" >&2; die "the backend stopped (log: $backend_log)"; }
  kill -0 "$web_pid" 2>/dev/null || { tail -n 30 "$web_log" >&2; die "Vite stopped (log: $web_log)"; }
  ((SECONDS < deadline)) || die "the backend or Vite did not answer within 5 minutes (logs: $logs)"
  sleep 2
done

ip="$(ipconfig getifaddr en0 2>/dev/null || hostname -I 2>/dev/null | awk '{print $1}' || true)"
echo
echo "dev.sh: the app is running${commit:+, frozen at commit $commit}"
echo "  Local:    http://localhost:$web_port/"
[[ -n "$ip" ]] && echo "  Network:  http://$ip:$web_port/"
echo "  Backend:  http://localhost:$backend_port/ (logs: $logs)"
echo "  Stop with Ctrl-C."

# Runs until interrupted, or until either process exits.
while kill -0 "$backend_pid" 2>/dev/null && kill -0 "$web_pid" 2>/dev/null; do sleep 2; done
die "the backend or Vite exited (logs: $logs)"
