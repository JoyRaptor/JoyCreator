#!/usr/bin/env bash
# ClipPanTest -- AUD-1b, off device: a video clip's / PiP's sound pan through the REAL Clip,
# ProjectStorage save/load, the export's VolumeAudioProcessor.forPiece and the preview PreviewPan.
#
# Classpath and stubs are run-workloss.sh's (which are run-audioid.sh's).
# Positive control: CLIPPAN_BASE=<git rev> compiles Clip, ProjectStorage and VolumeAudioProcessor
# from that revision (before AUD-1b): the pan checks must FAIL there.
#
# Usage:  bash tools/jvm-harness/run-clippan.sh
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

OUT=tools/jvm-harness/out-clippan
rm -rf "$OUT"; mkdir -p "$OUT"

SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'
if [ -n "${CLIPPAN_BASE:-}" ]; then
  BASE="$OUT/base-src"
  for f in model/Clip.java project/ProjectStorage.java export/VolumeAudioProcessor.java; do
    mkdir -p "$BASE/com/fadcam/ui/faditor/$(dirname "$f")"
    git show "$CLIPPAN_BASE:app/src/main/java/com/fadcam/ui/faditor/$f" \
      > "$BASE/com/fadcam/ui/faditor/$f" || exit 1
  done
  SRC="$BASE;$SRC"
  echo "(positive control: Clip, ProjectStorage, VolumeAudioProcessor from $CLIPPAN_BASE)"
fi

ARGS=$(mktemp); RUNARGS=$(mktemp)
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT";
  printf -- '-cp "%s"\n' "$CP";
  printf -- '-sourcepath "%s"\n' "$SRC"; } > "$ARGS"
printf -- '-cp "%s;%s"\n' "$OUT" "$CP" > "$RUNARGS"

javac @"$ARGS" tools/jvm-harness/WorkLossStorageTest.java tools/jvm-harness/ClipPanTest.java || exit 1
# Positive control on the COMPILE itself — the run-matte lesson.
[ -f "$OUT/ClipPanTest.class" ] || { echo "no ClipPanTest class — the compile did not run"; exit 1; }

# The ProjectStorage closure compiles stubs-clipwarp's Build (no DEVICE); at run time media3's Util
# needs the real field, so android.jar's Build must answer (run-audiobuses.sh's fix).
rm -f "$OUT"/android/os/Build.class "$OUT"/android/os/Build\$*.class
java @"$RUNARGS" ClipPanTest
