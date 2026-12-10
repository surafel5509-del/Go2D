#!/usr/bin/env bash
# Fetches the external toolchain used by tools/local-build.sh into tools/local/.
# tools/local/ is git-ignored: these are build inputs, not project sources.
#
# Sources:
#   jdk                -> PyPI  (jdk4py wheel contains a full Temurin JRE)
#   kotlinc            -> npm   (kotlin-compiler package contains kotlinc-jvm)
#   jars               -> GitHub (coroutines / serialization jars, android.jar)
#   libgdx, ashley     -> GitHub source tarballs (read by kotlinc for type info)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOCAL="$ROOT/tools/local"
JARS="$LOCAL/jars"
SRC="$LOCAL/src"
mkdir -p "$LOCAL" "$JARS" "$SRC"

log() { printf '\033[1;36m[fetch]\033[0m %s\n' "$*"; }

if [ ! -d "$LOCAL/jdk" ]; then
  log "fetching JDK (jdk4py from PyPI)"
  cd "$LOCAL"
  URL=$(curl -s https://pypi.org/pypi/jdk4py/json | python3 -c \
    "import json,sys; d=json.load(sys.stdin); print([f['url'] for f in d['urls'] if 'manylinux' in f['filename'] and 'x86_64' in f['filename']][0])")
  curl -sL -o jdk4py.whl "$URL"
  python3 -c "import zipfile; zipfile.ZipFile('jdk4py.whl').extractall('jdk')"
  rm jdk4py.whl
  chmod +x jdk/jdk4py/java-runtime/bin/* || true
fi

if [ ! -d "$LOCAL/kotlinc" ]; then
  log "fetching Kotlin compiler (npm kotlin-compiler)"
  npm install --prefix "$LOCAL/kotlinc" kotlin-compiler@2.5.0 --no-audit --no-fund --silent
fi

fetch_jar() { # <url-or-gh-path> <dest>
  local dest="$JARS/$2"
  [ -s "$dest" ] && return 0
  log "fetching $2"
  curl -sL -o "$dest" "$1"
}

# Maven Central mirror via GitHub contents API (raw media type).
gh_raw() { # <owner/repo> <path> <dest>
  [ -s "$JARS/$3" ] && return 0
  log "fetching $3 (github)"
  gh api "repos/$1/contents/$2" -H 'Accept: application/vnd.github.raw' > "$JARS/$3"
}

gh_raw ReyRom-Edu/RMP \
  "Resources/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/kotlinx-coroutines-core-jvm-1.9.0.jar" \
  kotlinx-coroutines-core-jvm-1.9.0.jar
gh_raw Abhinav2011VS/MC-Server-1 \
  "libraries/org/jetbrains/kotlinx/kotlinx-serialization-json-jvm/1.7.3/kotlinx-serialization-json-jvm-1.7.3.jar" \
  kotlinx-serialization-json-jvm-1.7.3.jar
gh_raw Abhinav2011VS/MC-Server-1 \
  "libraries/org/jetbrains/kotlinx/kotlinx-serialization-core-jvm/1.7.3/kotlinx-serialization-core-jvm-1.7.3.jar" \
  kotlinx-serialization-core-jvm-1.7.3.jar
gh_raw Sable/android-platforms android-34/android.jar android.jar

if [ ! -d "$SRC/libgdx-1.12.1" ]; then
  log "fetching libGDX 1.12.1 sources"
  curl -sL -o "$SRC/libgdx.tgz" https://codeload.github.com/libgdx/libgdx/tar.gz/refs/tags/1.12.1
  tar xzf "$SRC/libgdx.tgz" -C "$SRC"
  rm "$SRC/libgdx.tgz"
fi

if [ ! -d "$SRC/ashley-1.7.4" ]; then
  log "fetching Ashley 1.7.4 sources"
  curl -sL -o "$SRC/ashley.tgz" https://codeload.github.com/libgdx/ashley/tar.gz/refs/tags/1.7.4
  tar xzf "$SRC/ashley.tgz" -C "$SRC"
  rm "$SRC/ashley.tgz"
fi

log "toolchain ready under tools/local/"
