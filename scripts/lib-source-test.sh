#!/usr/bin/env bash
# Self-test for scripts/lib-source.sh. Offline: a fake Gradle cache and a file:// repository in a
# temp directory, so it never touches ~/.gradle, ~/.cache or the network. Run from anywhere:
#
#   scripts/lib-source-test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")" && pwd)/lib-source.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
failures=0
export GRADLE_USER_HOME="$tmp/gradle" XDG_CACHE_HOME="$tmp/cache" LIB_SOURCE_REPO="file://$tmp/repo"
cache="$GRADLE_USER_HOME/caches/modules-2/files-2.1"

# A sources jar holding one file, A.java, whose text is its version.
sources_jar() {
  local at="$1" version="$2" src="$tmp/src-$RANDOM"
  mkdir -p "$src" "$(dirname "$at")"
  echo "class A {} // $version" >"$src/A.java"
  (cd "$src" && zip -q "$at" A.java)
}
# Gradle's layout: <group>/<artifact>/<version>/<sha1>/<file>.
cached() { mkdir -p "$cache/com.example/$1/$2/$3" && touch "$cache/com.example/$1/$2/$3/$4"; }

cached lib 1.9.0 aaa lib-1.9.0.jar
cached lib 1.10.0 bbb lib-1.10.0.jar
cached lib 2.0.0 ccc lib-2.0.0.pom # a .pom alone is not a version of the jar
sources_jar "$cache/com.example/lib/1.10.0/ddd/lib-1.10.0-sources.jar" 1.10.0
cached remote 3.1 eee remote-3.1.jar
sources_jar "$tmp/repo/com/example/remote/3.1/remote-3.1-sources.jar" 3.1

# check <name> <expected stdout fragment, or "fail"> <args...>
check() {
  local name="$1" want="$2" out
  shift 2
  if out="$("$script" "$@" 2>"$tmp/err")"; then
    if [[ "$want" != fail && "$out" == *"$want"* ]]; then
      echo "ok   $name"
      return
    fi
  elif [[ "$want" == fail ]]; then
    echo "ok   $name"
    return
  fi
  echo "FAIL $name: expected '$want', got '$out' ($(cat "$tmp/err"))"
  failures=$((failures + 1))
}

check highest-cached-version-from-gradle "/1.10.0/ddd/lib-1.10.0-sources.jar" com.example:lib
if grep -q 'lib 1.9.0 too' "$tmp/err"; then echo "ok   names-the-other-versions"; else
  echo "FAIL names-the-other-versions: $(cat "$tmp/err")"
  failures=$((failures + 1))
fi
check not-in-gradle-fetches-from-repo "$XDG_CACHE_HOME/family-app/sources/com.example/remote/3.1/remote-3.1-sources.jar" com.example:remote
check pinned-version "remote-3.1-sources.jar" com.example:remote:3.1
check unknown-artifact-fails fail com.example:nope
check no-sources-in-repo-fails fail com.example:lib:1.9.0
check bad-coordinates-fail fail com.example

dir="$("$script" com.example:remote --unpack 2>/dev/null || true)"
if grep -q '3.1' "$dir/A.java" 2>/dev/null; then echo "ok   unpack"; else
  echo "FAIL unpack: got '$dir'"
  failures=$((failures + 1))
fi

if [[ $failures -gt 0 ]]; then
  echo "lib-source-test: $failures case(s) failed" >&2
  exit 1
fi
