#!/usr/bin/env bash
# CutSkipTest: STU-cutskip, a player that is late over a cut does not move the playhead a clip too far. Runs the editor screen's
# own methods (CutSkipHostMaker copies them out of it). The classpath as in run-previewclock.sh.
# Usage:  bash tools/jvm-harness/run-cutskip.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

CP="$ANDROID_JAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"
CP="$CP$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')"

OUT=tools/jvm-harness/out-cutskip
rm -rf tools/jvm-harness/out-cutskip; mkdir -p "$OUT/gen"

java tools/jvm-harness/CutSkipHostMaker.java "$OUT/gen/CutSkipHost.java" || exit 1

ARGS=$(mktemp); RUNARGS=$(mktemp)
trap 'rm -f "$ARGS" "$RUNARGS"' EXIT
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" "$OUT/gen/CutSkipHost.java" tools/jvm-harness/CutSkipStage.java tools/jvm-harness/CutSkipTest.java || exit 1
[ -f "$OUT/CutSkipTest.class" ] || { echo "no class file: the compile did not run"; exit 1; }
java @"$RUNARGS" CutSkipTest
