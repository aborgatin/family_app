#!/usr/bin/env bash
# The home downloader (spec #235, ticket #269) on this Mac: this same program, started by launchd at
# login. Set-up notes: docs/architecture/deployment.md "The home downloader".
#
#   downloader/home.sh install https://<DOMAIN>   # sets it up and starts it; asks for the key. Again:
#                                                 # this checkout's program, and another key if given
#   downloader/home.sh status                     # whether it runs, and the end of its log
#   downloader/home.sh update                     # the newest yt-dlp, for the next job
#   downloader/home.sh stop | start               # until the next login; again
#   downloader/home.sh uninstall                  # stops it and removes all it has on this Mac
#
# Needs Python 3.11 or newer and ffmpeg (`brew install python ffmpeg`); PYTHON names another Python.
# All it has is in ~/Library/Application Support/<label> and ~/Library/LaunchAgents/<label>.plist,
# and nothing of it needs an administrator. FAMILY_DOWNLOADER_LABEL is for trying it beside the real
# one; it begins with the real one's name, as uninstall removes the folder called so. Runs in the
# bash of macOS (3.2).
set -euo pipefail
umask 077

name=io.github.aborgatin.family-downloader
label="${FAMILY_DOWNLOADER_LABEL:-$name}"
# Never another program's folder or launchd item.
[[ "$label" == "$name" || "$label" =~ ^"$name"-[A-Za-z0-9.-]+$ ]] || {
  echo "home: the label must be $name, or begin with $name-" >&2
  exit 2
}
folder="$HOME/Library/Application Support/$label"
plist="$HOME/Library/LaunchAgents/$label.plist"
log="$folder/log"
source="$(cd "$(dirname "$0")" && pwd)"
domain="gui/$(id -u)"

die() {
  echo "home: $1" >&2
  exit 1
}

loaded() { launchctl print "$domain/$label" >/dev/null 2>&1; }

stop() {
  loaded || return 0
  launchctl bootout "$domain/$label" 2>/dev/null || true
  for _ in $(seq 60); do # It stops what it is at; launchd kills it after 20 seconds.
    loaded || return 0
    sleep 0.5
  done
  die "launchd doesn't stop $label"
}

start() {
  [ -f "$plist" ] || die "not set up: downloader/home.sh install https://<DOMAIN>"
  loaded || launchctl bootstrap "$domain" "$plist"
}

find_python() {
  local name path
  for name in ${PYTHON:+"$PYTHON"} python3 python3.14 python3.13 python3.12 python3.11 \
    /opt/homebrew/bin/python3 /usr/local/bin/python3; do
    path="$(command -v "$name")" || continue
    if "$path" -c 'import sys; sys.exit(sys.version_info < (3, 11))' 2>/dev/null; then
      echo "$path"
      return
    fi
  done
  return 1
}

find_tool() {
  command -v "$1" || PATH=/opt/homebrew/bin:/usr/local/bin command -v "$1"
}

read_key() {
  local key=""
  if [ -t 0 ]; then
    printf 'DOWNLOADER_HOME_KEY of the server (not shown%s): ' \
      "$([ ! -f "$folder/key" ] || echo '; empty: the one there is')" >&2
    read -rs key || true
    echo >&2
  else
    read -r key || true
  fi
  if [ -n "$key" ]; then
    rm -f "$folder/key"
    printf '%s\n' "$key" >"$folder/key" # umask: its owner's only.
  fi
  [ -s "$folder/key" ] || die "no key given"
}

install() {
  local address="${1:-}" python ffmpeg ffprobe
  [[ "$address" == https://?* || "$address" == http://localhost:* ]] ||
    die "give the app's address: downloader/home.sh install https://<DOMAIN>"
  python="$(find_python)" || die "needs Python 3.11 or newer: brew install python"
  { ffmpeg="$(find_tool ffmpeg)" && ffprobe="$(find_tool ffprobe)"; } ||
    die "needs ffmpeg: brew install ffmpeg"

  mkdir -p "$folder" "$HOME/Library/LaunchAgents"
  chmod 700 "$folder"
  read_key
  stop
  rm -rf "$folder/program" "$folder/python" "$folder/bin"
  mkdir -p "$folder/program" "$folder/bin" "$folder/data"
  cp -R "$source/family_downloader" "$folder/program/"
  # All the programs it finds: yt-dlp would use others this Mac happens to have.
  ln -s "$ffmpeg" "$folder/bin/ffmpeg"
  ln -s "$ffprobe" "$folder/bin/ffprobe"
  "$python" -m venv "$folder/python"
  "$folder/python/bin/python" -m pip install --quiet --disable-pip-version-check --no-cache-dir \
    --no-deps --require-hashes -r "$source/requirements.txt"
  "$folder/python/bin/python" - "$label" "$folder" "$address" "$plist" <<'PYTHON'
import plistlib
import sys

label, folder, address, plist = sys.argv[1:]
agent = {
    "Label": label,
    "ProgramArguments": [folder + "/python/bin/python", "-m", "family_downloader"],
    "WorkingDirectory": folder + "/program",
    "EnvironmentVariables": {
        "DOWNLOADER_APP_URL": address,
        "DOWNLOADER_KEY_FILE": folder + "/key",
        "DOWNLOADER_DATA": folder + "/data",
        "PATH": folder + "/bin",
        "PYTHONUNBUFFERED": "1",
        "PYTHONDONTWRITEBYTECODE": "1",
    },
    "RunAtLoad": True,
    "KeepAlive": True,
    "ThrottleInterval": 60,
    # Gives way to whoever works at this Mac.
    "ProcessType": "Background",
    "Umask": 0o077,
    "StandardOutPath": folder + "/log",
    "StandardErrorPath": folder + "/log",
}
with open(plist, "wb") as file:
    plistlib.dump(agent, file)
PYTHON
  start
  echo "Set up. In a minute this should say that the app takes the key: downloader/home.sh status"
}

status() {
  if loaded; then
    launchctl print "$domain/$label" | sed -n -E 's/^	(state|pid|last exit code) = /\1: /p'
  else
    echo "state: not loaded"
  fi
  [ ! -f "$log" ] || tail -n 15 "$log"
}

update() {
  [ -x "$folder/python/bin/python" ] || die "not set up"
  cd "$folder/program"
  DOWNLOADER_DATA="$folder/data" PYTHONDONTWRITEBYTECODE=1 \
    "$folder/python/bin/python" -m family_downloader update
}

uninstall() {
  stop
  rm -f "$plist"
  rm -rf "$folder"
  echo "Removed. Now blank DOWNLOADER_HOME_KEY on the server, or its jobs wait for this Mac."
}

[ "$(uname)" = Darwin ] || die "is for a Mac; elsewhere run the image (deployment.md)"
[ "$(id -u)" != 0 ] || die "runs as you, not as root"
case "${1:-}" in
  install) install "${2:-}" ;;
  status | update | stop | start | uninstall) "$1" ;;
  *) sed -n '5,11s/^# *//p' "$0" >&2; exit 2 ;;
esac
