#!/usr/bin/env bash
# =============================================================================
# Go2D local build & test harness
#
# Compiles every module with the real Kotlin compiler and runs the unit test
# suite on a bare JVM. This is the same code the Gradle build compiles; it lets
# us verify the engine on machines without the Android SDK.
#
# Prerequisites (installed by tools/fetch-toolchain.sh into tools/local/):
#   - JDK (java), kotlinc 2.5, ECJ (java compiler for the bare JRE),
#     kotlinx-coroutines / serialization jars, libgdx + ashley Java sources,
#     android.jar
# Java libraries (libgdx/box2d/ashley) are compiled once with ECJ into
# tools/local/classes/ and reused as classpath for every Kotlin module.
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
CLASSES="$LOCAL/classes"
CP_GDX="$CLASSES/gdx"
CP_BOX2D="$CLASSES/box2d"
CP_ASHLEY="$CLASSES/ashley"
CP_ANDROID="$JARS/android.jar"
CP_BACKEND_ANDROID="$SRC/libgdx-1.12.1/backends/gdx-backend-android/src"
ECJ="$JARS/ecj.jar"

log() { printf '\033[1;36m[go2d]\033[0m %s\n' "$*"; }
die() { printf '\033[1;31m[go2d] ERROR:\033[0m %s\n' "$*" >&2; exit 1; }

check_env() {
  [ -x "$JAVA" ] || die "java not found at $JAVA (run tools/fetch-toolchain.sh)"
  [ -x "$KOTLINC" ] || die "kotlinc not found at $KOTLINC (run tools/fetch-toolchain.sh)"
  [ -f "$ECJ" ] || die "ecj.jar not found at $ECJ (run tools/fetch-toolchain.sh)"
  [ -d "$SRC/libgdx-1.12.1/gdx/src" ] || die "libgdx sources missing (run tools/fetch-toolchain.sh)"
}

# compile_java_libs: compile libgdx/box2d/ashley to class dirs once (ECJ).
# kotlinc cannot use raw .java source dirs as classpath, so the libraries are
# pre-compiled to tools/local/classes/<lib> and reused across builds.
compile_java_libs() {
  local shim="$LOCAL/shim"
  if [ ! -f "$CLASSES/gdx/.stamp" ]; then
    log "java-lib gdx: compiling with ECJ -> classes/gdx"
    mkdir -p "$CLASSES/gdx"
    find "$SRC/libgdx-1.12.1/gdx/src" -name '*.java' > "$OUT/.gdx-files.txt"
    if [ -d "$shim" ]; then find "$shim" -name '*.java' >> "$OUT/.gdx-files.txt"; fi
    "$JAVA" -jar "$ECJ" -17 -nowarn -proc:none -encoding UTF-8 \
      -d "$CLASSES/gdx" @"$OUT/.gdx-files.txt" || die "ecj: libgdx failed"
    touch "$CLASSES/gdx/.stamp"
  fi
  if [ ! -f "$CLASSES/box2d/.stamp" ]; then
    log "java-lib box2d: compiling with ECJ -> classes/box2d"
    mkdir -p "$CLASSES/box2d"
    find "$SRC/libgdx-1.12.1/extensions/gdx-box2d/gdx-box2d/src" -name '*.java' > "$OUT/.box2d-files.txt"
    "$JAVA" -jar "$ECJ" -17 -nowarn -proc:none -encoding UTF-8 \
      -cp "$CLASSES/gdx" -d "$CLASSES/box2d" @"$OUT/.box2d-files.txt" || die "ecj: gdx-box2d failed"
    touch "$CLASSES/box2d/.stamp"
  fi
  if [ ! -f "$CLASSES/ashley/.stamp" ]; then
    log "java-lib ashley: compiling with ECJ -> classes/ashley"
    mkdir -p "$CLASSES/ashley"
    find "$SRC/ashley-1.7.4/ashley/src" -name '*.java' > "$OUT/.ashley-files.txt"
    "$JAVA" -jar "$ECJ" -17 -nowarn -proc:none -encoding UTF-8 \
      -cp "$CLASSES/gdx" -d "$CLASSES/ashley" @"$OUT/.ashley-files.txt" || die "ecj: ashley failed"
    touch "$CLASSES/ashley/.stamp"
  fi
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
  compile_java_libs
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
  run_tests "$OUT/render" "$CP_CORE:$OUT/core:$OUT/testkit:$CP_GDX" "io.go2d.render"
}

cmd_check() { cmd_build && cmd_test; }

case "${1:-check}" in
  clean) cmd_clean ;;
  build) cmd_build ;;
  test)  cmd_test ;;
  check) cmd_check ;;
  *) die "unknown command: $1 (use clean|build|test|check)" ;;
esac
