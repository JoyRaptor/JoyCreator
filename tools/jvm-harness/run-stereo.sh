#!/usr/bin/env bash
# StereoGainTest (+ PreviewAudioTest when present): the volume processor on real PCM in every
# channel layout, and the preview's mute gate and fade clock (Codex round 2: R2-AUD-01..03, W1).
#
# Same classpath as run-lanechain.sh (real media3 audio classes, android.jar stubs).
# Usage:  bash tools/jvm-harness/run-stereo.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

RJAR="app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/defaultDebug/processDefaultDebugResources/R.jar"
[ -f "$RJAR" ] || echo "WARNING: no R.jar — run a real build once if R.* references fail"
CP="$ANDROID_JAR;$RJAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"

OUT=tools/jvm-harness/out-stereo
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

TESTS="StereoGainTest"
[ -f tools/jvm-harness/PreviewAudioTest.java ] && TESTS="$TESTS PreviewAudioTest" || echo "NOT RUN: PreviewAudioTest: its file is not there"
FILES=""; for t in $TESTS; do FILES="$FILES tools/jvm-harness/$t.java"; done
javac @"$ARGS" $FILES || exit 1
for t in $TESTS; do
  [ -f "$OUT/$t.class" ] || { echo "no $t class — compile did not run"; exit 1; }
done
for t in $TESTS; do java @"$RUNARGS" $t || exit 1; done
