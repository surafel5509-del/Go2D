#!/usr/bin/env bash
# =============================================================================
# Go2D local build & test harness
#
# Compiles every module with the real Kotlin compiler and runs the unit test
# suite on a bare JVM. This is the same code the Gradle build compiles; it lets
# us verify the engine on machines without the Android SDK.
#
# Prerequisites (installed by tools/fetch-toolchain.sh into tools/local/):
#   - JDK (java), kotlinc 2.5, kotlinx-coroutines / serialization jars,
#     libgdx + ashley Java sources, android.jar
#
# Usage: tools/local-build.sh [clean|build|test|check]
# =============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOCAL="$ROOT/tools/local"
OUT="$LOCAL/out"
JARS="$LOCAL/jars"
SRC="$LOCAL/src"

JAVA_HOME="${JAVA_HOME:-$LOCAL/jdk/jdk4py/java-runtime}"
JAVA="$JAVA_HOME/bin/java"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
KOTLINC="$LOCAL/kotlinc/node_modules/kotlin-compiler/bin/kotlinc-jvm"
KLIB="$LOCAL/kotlinc/node_modules/kotlin-compiler/lib"
SER_PLUGIN="$KLIB/kotlin-serialization-compiler-plugin.jar"
KOTLIN_RUNTIME="$KLIB/kotlin-stdlib.jar:$KLIB/kotlin-reflect.jar"

CP_CORE="$JARS/kotlinx-coroutines-core-jvm-1.9.0.jar:$JARS/kotlinx-serialization-core-jvm-1.7.3.jar:$JARS/kotlinx-serialization-json-jvm-1.7.3.jar"
CP_GDX="$SRC/libgdx-1.12.1/gdx/src"
CP_BOX2D="$SRC/libgdx-1.12.1/extensions/gdx-box2d/src"
CP_ASHLEY="$SRC/ashley-1.7.4/ashley/src"
CP_ANDROID="$JARS/android.jar"
CP_BACKEND_ANDROID="$SRC/libgdx-1.12.1/backends/gdx-backend-android/src"

log() { printf '\033[1;36m[go2d]\033[0m %s\n' "$*"; }
die() { printf '\033[1;31m[go2d] ERROR:\033[0m %s\n' "$*" >&2; exit 1; }

check_env() {
  [ -x "$JAVA" ] || die "java not found at $JAVA (run tools/fetch-toolchain.sh)"
  [ -x "$KOTLINC" ] || die "kotlinc not found at $KOTLINC (run tools/fetch-toolchain.sh)"
  [ -d "$SRC/libgdx-1.12.1/gdx/src" ] || die "libgdx sources missing (run tools/fetch-toolchain.sh)"
}

# compile_module <name> <output-dir> <classpath> <source-dir...>
compile_module() {
  local name="$1"; shift
  local outdir="$1"; shift
  local cp="$1"; shift
  local srcs=("$@")

  local files=()
  for d in "${srcs[@]}"; do
    [ -d "$d" ] || continue
    while IFS= read -r f; do files+=("$f"); done < <(find "$d" \( -name '*.kt' -o -name '*.java' \) | sort)
  done
  [ ${#files[@]} -gt 0 ] || { log "$name: no sources, skipping"; return 0; }

  mkdir -p "$outdir"
  log "$name: compiling ${#files[@]} files -> ${outdir#$ROOT/}"
  local rc=0
  "$KOTLINC" \
    -jvm-target 17 \
    -Xplugin="$SER_PLUGIN" \
    -nowarn \
    -cp "$cp" \
    -d "$outdir" \
    "${files[@]}" >"$outdir.compile.log" 2>&1 || rc=$?
  if [ "$rc" -ne 0 ] || grep -q "error:" "$outdir.compile.log"; then
    grep "error:" "$outdir.compile.log" | head -40 >&2
    die "$name: compilation failed (full log: $outdir.compile.log)"
  fi
}

run_tests() {
  local outdir="$1"; shift
  local cp="$1"; shift
  local scan_pkg="$1"; shift
  log "running tests ($scan_pkg)"
  local n=0
  local classes
  classes=$(find "$outdir" -name '*Test.class' ! -name '*$*' ! -name 'Go2DTest.class' | sed "s|$outdir/||;s|/|.|g;s|\.class$||" | sort)
  if [ -z "$classes" ]; then
    log "no tests under $scan_pkg (skipping)"
    return 0
  fi
  for cls in $classes; do
    "$JAVA" -cp "$outdir:$cp:$KOTLIN_RUNTIME" io.go2d.testkit.TestRunner "$cls" || return 1
    n=$((n+1))
  done
  log "$n test classes executed"
}

cmd_clean() { rm -rf "$OUT"; log "cleaned $OUT"; }

cmd_build() {
  check_env
  mkdir -p "$OUT"
  compile_module testkit "$OUT/testkit" "" \
    "$ROOT/testkit/src/main/kotlin"
  compile_module core "$OUT/core" "$CP_CORE:$OUT/testkit" \
    "$ROOT/core/src/main/kotlin" "$ROOT/core/src/test/kotlin"
  compile_module render "$OUT/render" "$CP_CORE:$OUT/core:$OUT/testkit:$CP_GDX" \
    "$ROOT/render/src/main/kotlin" "$ROOT/render/src/test/kotlin"
  compile_module physics "$OUT/physics" "$CP_CORE:$OUT/core:$OUT/testkit:$CP_GDX:$CP_BOX2D" \
    "$ROOT/physics/src/main/kotlin" "$ROOT/physics/src/test/kotlin"
  compile_module audio "$OUT/audio" "$CP_CORE:$OUT/core:$OUT/testkit:$CP_GDX" \
    "$ROOT/audio/src/main/kotlin" "$ROOT/audio/src/test/kotlin"
  compile_module assets "$OUT/assets" "$CP_CORE:$OUT/core:$OUT/testkit:$CP_GDX" \
    "$ROOT/assets/src/main/kotlin" "$ROOT/assets/src/test/kotlin"
  compile_module runtime "$OUT/runtime" "$CP_CORE:$OUT/core:$OUT/render:$OUT/physics:$OUT/audio:$OUT/assets:$OUT/testkit:$CP_GDX:$CP_BOX2D:$CP_ASHLEY" \
    "$ROOT/runtime/src/main/kotlin" "$ROOT/runtime/src/test/kotlin"
  compile_module editor "$OUT/editor" "$CP_CORE:$OUT/core:$OUT/render:$OUT/physics:$OUT/audio:$OUT/assets:$OUT/runtime:$OUT/testkit:$CP_GDX:$CP_BOX2D" \
    "$ROOT/editor/src/main/kotlin" "$ROOT/editor/src/test/kotlin"
  compile_module app "$OUT/app" "$CP_CORE:$OUT/core:$OUT/render:$OUT/physics:$OUT/audio:$OUT/assets:$OUT/runtime:$OUT/editor:$OUT/testkit:$CP_GDX:$CP_BOX2D:$CP_ANDROID:$CP_BACKEND_ANDROID" \
    "$ROOT/app/src/main/kotlin"
  log "build complete"
}

cmd_test() {
  check_env
  [ -d "$OUT/core" ] || cmd_build
  run_tests "$OUT/testkit" "" "io.go2d.testkit"
  run_tests "$OUT/core" "$CP_CORE:$OUT/testkit" "io.go2d.core"
}

cmd_check() { cmd_build && cmd_test; }

case "${1:-check}" in
  clean) cmd_clean ;;
  build) cmd_build ;;
  test)  cmd_test ;;
  check) cmd_check ;;
  *) die "unknown command: $1 (use clean|build|test|check)" ;;
esac
