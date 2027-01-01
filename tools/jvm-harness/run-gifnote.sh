#!/usr/bin/env bash
# GifNoteTest (STU-giftrack): a clip made of a GIF, saved and opened again, here and by an older app.
# Against an older app's model and storage too: GIFNOTE_BASE=<git rev> bash tools/jvm-harness/run-gifnote.sh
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

OUT=tools/jvm-harness/out-gifnote.$$
trap 'rm -rf "tools/jvm-harness/out-gifnote.$$"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT/c"
# jar comes with javac; unzip is not on every machine
(cd "$OUT" && jar xf ../../../app/libs/ffmpeg-kit-full-6.0-2.LTS.aar classes.jar && mv classes.jar ffmpeg.jar) || { echo "no classes.jar out of the ffmpeg library"; exit 1; }
CP="$CP;$OUT/ffmpeg.jar"
SRC='tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;app/src/main/java;studiokit/src/main/java'
{ echo "-nowarn"; echo "-encoding UTF-8"; printf -- '-cp "%s"\n' "$CP"; printf -- '-sourcepath "%s"\n' "$SRC"; } > "$OUT/args"
printf -- '-cp "%s/c;%s"\n' "$OUT" "$CP" > "$OUT/run"
javac @"$OUT/args" -d "$OUT/c" tools/jvm-harness/WorkLossStorageTest.java tools/jvm-harness/GifNoteTest.java tools/jvm-harness/GifNoteWrite.java || exit 1
[ -f "$OUT/c/GifNoteTest.class" ] || { echo "no GifNoteTest class: the compile did not run"; exit 1; }
rm -f "$OUT"/c/android/os/Build.class "$OUT"/c/android/os/Build\$*.class
mkdir -p "$OUT/projects"
java @"$OUT/run" GifNoteTest write "$OUT/projects" || exit 1
java @"$OUT/run" GifNoteTest read "$OUT/projects" || exit 1
if [ -z "${GIFNOTE_BASE:-}" ]; then echo "NOT RUN: an older app opening the same project: GIFNOTE_BASE is not set"; exit 0; fi
mkdir -p "$OUT/old" "$OUT/oldsrc"
git archive "$GIFNOTE_BASE" app/src/main/java studiokit/src/main/java | tar -x -C "$OUT/oldsrc" || exit 1
printf 'public class GifNoteWrite { static void write(java.io.File f) { throw new IllegalStateException(); } }\n' > "$OUT/oldsrc/GifNoteWrite.java"
{ echo "-nowarn"; echo "-encoding UTF-8"; printf -- '-cp "%s"\n' "$CP"; printf -- '-sourcepath "%s"\n' "tools/jvm-harness/stubs-clipwarp;tools/jvm-harness/stubs;$OUT/oldsrc/app/src/main/java;$OUT/oldsrc/studiokit/src/main/java"; } > "$OUT/oldargs"
printf -- '-cp "%s/old;%s"\n' "$OUT" "$CP" > "$OUT/oldrun"
javac @"$OUT/oldargs" -d "$OUT/old" tools/jvm-harness/WorkLossStorageTest.java tools/jvm-harness/GifNoteTest.java "$OUT/oldsrc/GifNoteWrite.java" || exit 1
rm -f "$OUT"/old/android/os/Build.class "$OUT"/old/android/os/Build\$*.class
echo "(the app of $GIFNOTE_BASE)"
java @"$OUT/oldrun" GifNoteTest read "$OUT/projects"
