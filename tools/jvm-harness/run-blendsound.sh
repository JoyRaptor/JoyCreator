#!/usr/bin/env bash
# BlendSoundTest — STU-transfade: both clips are heard under a transition, crossing over.
#
# Same classpath archaeology as run-matte.sh (real model classes, so android.net.Uri and
# gson resolve); see that script's header. AudioClip's Uri is never CALLED, only stored,
# so the android.jar stub is safe to hold.
#
# Usage:  bash tools/jvm-harness/run-blendsound.sh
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

OUT=tools/jvm-harness/out-blendsound
case "$OUT" in tools/jvm-harness/out-?*) rm -rf "$OUT" ;; *) echo "not a test folder: $OUT"; exit 1 ;; esac
mkdir -p "$OUT"

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/BlendSoundTest.java || exit 1
[ -f "$OUT/BlendSoundTest.class" ] || { echo "no BlendSoundTest class — compile did not run"; exit 1; }
java @"$RUNARGS" BlendSoundTest || exit 1
