#!/usr/bin/env bash
# Go2D core build & verification pipeline.
#
# Compiles the pure-KVM engine modules (:core, :engine, :tools) with kotlinc and
# runs the full engine test suite plus the headless runtime demo. This script
# does NOT build the Android APK - see docs/BUILDING.md for the Gradle/CI path.
#
# Requirements (auto-detected, override with env vars):
#   JAVA_HOME / JDK      any JDK/JRE 17+
#   KOTLINC / kotlin-compiler  a Kotlin JVM compiler
#
# Examples:
#   ./build-core.sh                 # build + test everything
#   ./build-core.sh --demo          # build + run the headless demo
#   ./build-core.sh --assets        # build + regenerate sample assets
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BUILD="$ROOT/build/core"
CLASSES="$BUILD/classes"
LIBS="$BUILD/libs"
mkdir -p "$CLASSES" "$LIBS"

# ---------------------------------------------------------------------------
# Toolchain detection
# ---------------------------------------------------------------------------
find_java_home() {
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then echo "$JAVA_HOME"; return; fi
  if command -v java >/dev/null 2>&1; then
    dirname "$(dirname "$(readlink -f "$(command -v java)")")"; return
  fi
  # jdk4py (pip) fallback - common in CI sandboxes
  local pyhome
  pyhome="$(python3 - <<'PY' 2>/dev/null || true
import jdk4py, os
print(os.path.join(os.path.dirname(jdk4py.__file__), "java-runtime"))
PY
)"
  if [ -n "$pyhome" ] && [ -x "$pyhome/bin/java" ]; then echo "$pyhome"; return; fi
  echo ""
}

find_kotlinc() {
  if [ -n "${KOTLINC:-}" ] && [ -x "$KOTLINC" ]; then echo "$KOTLINC"; return; fi
  if command -v kotlinc >/dev/null 2>&1; then command -v kotlinc; return; fi
  for p in "$HOME/.npm/kotlin-compiler/bin/kotlinc" /usr/local/lib/node_modules/kotlin-compiler/bin/kotlinc; do
    [ -x "$p" ] && { echo "$p"; return; }
  done
  # kotlinc shipped by the kotlin-compiler npm package
  local npxkc
  npxkc="$(npm root -g 2>/dev/null || true)/kotlin-compiler/bin/kotlinc"
  [ -x "$npxkc" ] && { echo "$npxkc"; return; }
  echo ""
}

JAVA_HOME="$(find_java_home)"
KOTLINC="$(find_kotlinc)"
if [ -z "$JAVA_HOME" ] || [ -z "$KOTLINC" ]; then
  echo "ERROR: could not find a JVM or kotlinc." >&2
  echo "Set JAVA_HOME and KOTLINC, install a JDK, or 'pip install jdk4py'." >&2
  exit 127
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# Kotlin stdlib needed at runtime (kotlinc's own lib directory is the portable source)
KOTLIN_STDLIB="$(dirname "$KOTLINC")/../lib/kotlin-stdlib.jar"
[ -f "$KOTLIN_STDLIB" ] || KOTLIN_STDLIB=""
if [ -n "$KOTLIN_STDLIB" ]; then
  echo ">> stdlib: $KOTLIN_STDLIB"
fi
echo ">> java:   $JAVA_HOME/bin/java"
echo ">> kotlinc: $KOTLINC"

# ---------------------------------------------------------------------------
# Collect sources
# ---------------------------------------------------------------------------
collect_sources() {
  local dir="$1" out=""
  [ -d "$dir" ] || { echo ""; return; }
  out="$(find "$dir" -name '*.kt' -print | sort)"
  echo "$out"
}

SRC_CORE="$(collect_sources "$ROOT/core/src/main/kotlin")"
SRC_ENGINE="$(collect_sources "$ROOT/engine/src/main/kotlin")"
SRC_TOOLS="$(collect_sources "$ROOT/tools/src/main/kotlin")"
TESTS="$( { collect_sources "$ROOT/core/src/test/kotlin"; collect_sources "$ROOT/engine/src/test/kotlin"; } | sort -u)"

[ -n "$SRC_CORE" ]   || { echo "no core sources"; exit 1; }
[ -n "$SRC_ENGINE" ] || { echo "no engine sources"; exit 1; }

# ---------------------------------------------------------------------------
# Compile
# ---------------------------------------------------------------------------
compile() {
  local label="$1"; shift
  local out status
  if out="$("$KOTLINC" "$@" 2>&1)"; then status=0; else status=$?; fi
  # print only diagnostics, keep going so all errors are visible in one pass
  echo "$out" | grep -E '(warning|error):' || true
  if [ $status -ne 0 ]; then
    echo "ERROR: $label failed to compile (kotlinc exit $status)" >&2
    echo "$out" | grep -E 'error:' | head -40 >&2 || true
    exit 1
  fi
}

echo ">> compiling core ($(printf '%s\n' "$SRC_CORE" | grep -c .) files)"
compile "core" $SRC_CORE -module-name go2d-core -jvm-target 17 -d "$CLASSES"

echo ">> compiling engine ($(printf '%s\n' "$SRC_ENGINE" | grep -c .) files)"
compile "engine" $SRC_ENGINE -classpath "$CLASSES" -module-name go2d-engine -jvm-target 17 -d "$CLASSES"

if [ -n "$SRC_TOOLS" ]; then
  echo ">> compiling tools ($(printf '%s\n' "$SRC_TOOLS" | grep -c .) files)"
  compile "tools" $SRC_TOOLS -classpath "$CLASSES" -module-name go2d-tools -jvm-target 17 -d "$CLASSES"
fi

if [ -n "$TESTS" ]; then
  echo ">> compiling tests ($(printf '%s\n' "$TESTS" | grep -c .) files)"
  compile "tests" $TESTS -classpath "$CLASSES" -module-name go2d-tests -jvm-target 17 -d "$CLASSES"
fi

# ---------------------------------------------------------------------------
# Run
# ---------------------------------------------------------------------------
run_main() {
  local cls="$1"; shift
  local cp="$CLASSES"
  [ -n "$KOTLIN_STDLIB" ] && cp="$cp:$KOTLIN_STDLIB"
  "$JAVA_HOME/bin/java" -classpath "$cp" "$cls" "$@"
}

if [ -n "$TESTS" ]; then
  echo ">> running engine test suite"
  run_main com.go2d.test.RunAllTestsKt
fi

case "${1:-}" in
  --demo)
    echo ">> running headless demo"
    run_main com.go2d.tools.HeadlessDemoKt
    ;;
  --assets)
    echo ">> generating sample assets"
    run_main com.go2d.tools.AssetGeneratorKt "$ROOT/samples"
    ;;
  *) ;;
esac

echo ">> core build OK"
