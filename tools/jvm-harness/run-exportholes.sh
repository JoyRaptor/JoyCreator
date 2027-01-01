#!/usr/bin/env bash
# ExportHolesTest - STU-exportholes: a film whose sound has holes, through the export's real sound path (Media3's AudioGraphInput,
# ClockFit, PieceSpan, SpanEnd) without Clean. Usage:  bash tools/jvm-harness/run-exportholes.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
if [ -z "$ANDROID_JAR" ]; then echo "no android.jar under $SDK/platforms"; exit 1; fi

M3=$(grep '^media3.patched.path' local.properties 2>/dev/null | cut -d= -f2- | tr -d '\r')
if [ -z "$M3" ]; then M3="/tmp/media3-patched"; fi

CP="$ANDROID_JAR"
CP="$CP;$(find "$HOME/.gradle/caches" -path '*/transforms/*' -name '*.jar' 2>/dev/null | sed 's|^/c/|C:/|' | tr '\n' ';')"
CP="$CP$(find "$M3/libraries" \( -path '*compile_library_classes_jar*' -o -path '*runtime_library_classes_jar*' \) -name 'classes.jar' 2>/dev/null | tr '\n' ';')"
CP="$CP$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | sed 's|^/c/|C:/|')"

OUT=tools/jvm-harness/out-exportholes
case "$OUT" in tools/jvm-harness/out-?*) rm -rf "$OUT" ;; *) echo "not a test folder: $OUT"; exit 1 ;; esac
mkdir -p "$OUT"

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  echo '-sourcepath "tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java"'; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/ExportHolesTest.java tools/jvm-harness/LateSoundTest.java tools/jvm-harness/BunchCutTest.java tools/jvm-harness/PickedTest.java \
  app/src/main/java/com/fadcam/ui/faditor/export/SoundStamps.java app/src/main/java/com/fadcam/ui/faditor/export/ClockFit.java app/src/main/java/com/fadcam/ui/faditor/export/Mp4AudioTimes.java app/src/main/java/com/fadcam/ui/faditor/export/AacIndex.java tools/jvm-harness/exportholes/android/media/MediaExtractor.java \
  tools/jvm-harness/exportholes/android/media/MediaCodec.java tools/jvm-harness/exportholes/android/util/SparseArray.java \
  tools/jvm-harness/stubs/android/os/SystemClock.java || exit 1
[ -f "$OUT/androidx/media3/transformer/ExportHolesTest.class" ] || { echo "no ExportHolesTest class — compile did not run"; exit 1; }
BAD=0
java @"$RUNARGS" androidx.media3.transformer.ExportHolesTest || BAD=1
java @"$RUNARGS" androidx.media3.transformer.BunchCutTest || BAD=1     # STU-bunchcut: many pieces stamped at once
java @"$RUNARGS" androidx.media3.transformer.LateSoundTest || BAD=1     # STU-latesound: a sound that begins later than its picture
java @"$RUNARGS" androidx.media3.transformer.PickedTest || BAD=1     # STU-aacindex: a picked film whose sound begins before 0
exit $BAD
