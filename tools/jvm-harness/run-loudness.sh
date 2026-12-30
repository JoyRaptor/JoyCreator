#!/usr/bin/env bash
# LoudnessRealFfmpegTest -- HYG5-b: loudness normalisation (EBU R128) with a real ffmpeg.
#
# The REAL LoudnessAnalyzer compiled against stubs-ffmpeg, whose FFmpegKit runs the desktop ffmpeg on the app's own
# command lines: measure, two-pass loudnorm to -16 LUFS into a ".loudnorm.tmp" name, measure again, Clean chain,
# silence refused. Needs ffmpeg on PATH (or HARNESS_FFMPEG=<path>). Break test (12-11): without "-f mp4" in the
# apply pass the .loudnorm.tmp output cannot be opened and it fails.
#
# Usage:  bash tools/jvm-harness/run-loudness.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
FF="${HARNESS_FFMPEG:-$(command -v ffmpeg)}"
[ -n "$FF" ] || { echo "NOT RUN: the whole suite: no ffmpeg on this machine"; exit 77; }
SDK="${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}"
ANDROID_JAR=$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 | sed 's|^/c/|C:/|')
[ -n "$ANDROID_JAR" ] || { echo "no android.jar under $SDK/platforms"; exit 1; }
# androidx annotations only; the real ffmpeg-kit jar is left out so stubs-ffmpeg is what compiles.
ANNO=$(find "$HOME/.gradle/caches" -name 'annotation-1*.jar' 2>/dev/null | grep -v sources | head -1 | sed 's|^/c/|C:/|')
CP="$ANDROID_JAR;$ANNO"
OUT=tools/jvm-harness/out-loudness
rm -rf "$OUT"; mkdir -p "$OUT"
SRC='tools/jvm-harness/stubs-ffmpeg;tools/jvm-harness/stubs;app/src/main/java'
javac -nowarn -encoding UTF-8 -d "$OUT" -cp "$CP" -sourcepath "$SRC" tools/jvm-harness/LoudnessRealFfmpegTest.java || exit 1
[ -f "$OUT/LoudnessRealFfmpegTest.class" ] || { echo "no class - the compile did not run"; exit 1; }
FFW=$(cygpath -w "$FF" 2>/dev/null || echo "$FF")
java -cp "$OUT;$CP" -Dharness.ffmpeg="$FFW" LoudnessRealFfmpegTest
