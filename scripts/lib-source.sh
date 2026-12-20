#!/usr/bin/env bash
# Finds a backend dependency's sources jar, to read a library's code instead of guessing from its
# docs, from any directory:
#
#   scripts/lib-source.sh io.modelcontextprotocol.sdk:mcp-core            # prints the jar's path
#   scripts/lib-source.sh io.modelcontextprotocol.sdk:mcp-core --unpack   # unpacks it, prints the dir
#   scripts/lib-source.sh org.springframework.ai:spring-ai-mcp:1.1.8      # a version of your choice
#
# Without a version it takes the one in Gradle's cache (~/.gradle/caches/modules-2/files-2.1, or
# $GRADLE_USER_HOME's), which a backend build put there; when the cache holds several versions it
# takes the highest and names the others on stderr (pin one with group:artifact:version). The
# sources jar comes from that cache when Gradle downloaded it (an IDE does), else from Maven Central
# (LIB_SOURCE_REPO overrides the repository URL) into ~/.cache/family-app/sources/. --unpack
# extracts it next to the jar, once, and prints that directory: Read or grep the files in it.
#
# Self-test (offline: a fake cache and a file:// repository): scripts/lib-source-test.sh
set -euo pipefail

usage() {
  echo "usage: $0 <group:artifact[:version]> [--unpack]" >&2
  exit 2
}
coords=""
unpack=false
for arg in "$@"; do
  case "$arg" in
    --unpack) unpack=true ;;
    -*) usage ;;
    *) [[ -z "$coords" ]] || usage; coords="$arg" ;;
  esac
done
[[ -n "$coords" ]] || usage

die() {
  echo "lib-source.sh: $*" >&2
  exit 1
}

IFS=: read -r group artifact version extra <<<"$coords"
[[ -n "$group" && -n "$artifact" && -z "$extra" ]] || usage

gradle_cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
repo="${LIB_SOURCE_REPO:-https://repo1.maven.org/maven2}"
own_cache="${XDG_CACHE_HOME:-$HOME/.cache}/family-app/sources"

if [[ -z "$version" ]]; then
  # Versions with a jar of the artifact in Gradle's cache (a .pom alone is a BOM or a parent).
  versions="$(
    find "$gradle_cache/$group/$artifact" -mindepth 3 -maxdepth 3 -name "$artifact-*.jar" \
      ! -name '*-sources.jar' ! -name '*-javadoc.jar' 2>/dev/null |
      awk -F/ '{ print $(NF-2) }' | sort -u -V || true
  )"
  [[ -n "$versions" ]] ||
    die "$group:$artifact is not in Gradle's cache ($gradle_cache): build the backend first, check the name, or give a version (group:artifact:version)."
  version="$(tail -n 1 <<<"$versions")"
  others="$(sed '$d' <<<"$versions" | paste -sd ' ' -)"
  [[ -z "$others" ]] ||
    echo "lib-source.sh: Gradle's cache has $artifact $others too; taking $version (pin one with $group:$artifact:<version>)" >&2
fi

name="$artifact-$version-sources.jar"
jar="$(find "$gradle_cache/$group/$artifact/$version" -mindepth 2 -maxdepth 2 -name "$name" 2>/dev/null | sed -n 1p || true)"
if [[ -z "$jar" ]]; then
  jar="$own_cache/$group/$artifact/$version/$name"
  if [[ ! -s "$jar" ]]; then
    mkdir -p "$(dirname "$jar")"
    url="$repo/${group//.//}/$artifact/$version/$name"
    curl -fsSL -o "$jar.part" "$url" || {
      rm -f "$jar.part"
      die "no sources jar at $url (does $group:$artifact:$version publish sources?)"
    }
    mv "$jar.part" "$jar"
  fi
fi

if ! $unpack; then
  echo "$jar"
  exit 0
fi
dir="$own_cache/$group/$artifact/$version/src"
if [[ ! -d "$dir" ]]; then
  unzip -q -o "$jar" -d "$dir.part" || { rm -rf "$dir.part"; die "could not unpack $jar"; }
  mv "$dir.part" "$dir"
fi
echo "$dir"
