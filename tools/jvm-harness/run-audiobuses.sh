#!/usr/bin/env bash
# AudioBusesTest — W1-P020 sound groups (buses) and the 12-10 per-clip order ruling
# (voice clean-up, then effect cards, then volume and fades, on every path).
#
# Runs the REAL group model, its JSON through the REAL ProjectStorage pair (stub Context, as
# run-audioid.sh), the export plan (AudioBusPlan, StemPlan) and the group chain on synthetic
# 16-bit PCM through configure/queueInput/queueEndOfStream like the export pipeline does.
# Classpath: run-audiofxcards.sh's media3 jars + R.jar, plus run-audioid.sh's stubs and gson.
#
# Usage:  bash tools/jvm-harness/run-audiobuses.sh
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
CP="$CP$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')"

OUT=tools/jvm-harness/out-audiobuses
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/AudioBusesTest.java || exit 1
[ -f "$OUT/AudioBusesTest.class" ] || { echo "no AudioBusesTest class — compile did not run"; exit 1; }
# The ProjectStorage closure compiles stubs-clipwarp's Build (no DEVICE); at run time media3's Util
# needs the real field, so android.jar's Build must answer (its constants were inlined at compile).
rm -f "$OUT"/android/os/Build.class "$OUT"/android/os/Build\$*.class
java @"$RUNARGS" AudioBusesTest || exit 1
