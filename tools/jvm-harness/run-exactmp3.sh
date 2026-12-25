#!/usr/bin/env bash
# ExactMp3Test - W1-P014 edges (12-25): a cut in an MP3 whose bitrate changes lands where it was made. The app's own player
# code (Media3's readers) reads the songs; ffmpeg makes them, so it needs ffmpeg.
set -u
cd "$(dirname "$0")/../.." || exit 1
command -v ffmpeg > /dev/null && command -v ffprobe > /dev/null || { echo "ExactMp3Test: SKIPPED, no ffmpeg here"; exit 0; }

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

CP="$ANDROID_JAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" -path '*compile_library_classes_jar*' -name 'classes.jar' 2>/dev/null | tr '\n' ';')"
CP="$CP$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')"

OUT=tools/jvm-harness/out-exactmp3
rm -rf "$OUT"; mkdir -p "$OUT"

ARGS=$(mktemp); RUNARGS=$(mktemp)
trap 'rm -f "$ARGS" "$RUNARGS"' EXIT
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" $(find tools/jvm-harness/stubs-soundcuts/android -name "*.java") tools/jvm-harness/ExactMp3Test.java || exit 1
[ -f "$OUT/ExactMp3Test.class" ] || { echo "no class file: the compile did not run"; exit 1; }
java @"$RUNARGS" ExactMp3Test
