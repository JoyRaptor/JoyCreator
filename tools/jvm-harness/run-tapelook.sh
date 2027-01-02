#!/usr/bin/env bash
# TapeLookTest: STU-tapeproj, a tape's settings as text: kept in a project, copied into another, and what is refused.
#   bash tools/jvm-harness/run-tapelook.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
GSON=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2" -name 'gson-2*.jar' 2>/dev/null | head -1 | tr '\\' '/' | sed 's|^/c/|C:/|')
if [ -z "$GSON" ]; then echo "no gson jar in the gradle cache"; exit 1; fi

OUT=tools/jvm-harness/out-tapelook
rm -rf tools/jvm-harness/out-tapelook; mkdir -p "$OUT/stand-in" "$OUT/classes"
F=app/src/main/java/com/fadcam/ui/faditor
# The reader of sounds needs a phone; a look needs only where it splits them as shipped, taken from the reader itself.
{ echo "package com.fadcam.ui.faditor.waveform;"; echo "public class BandWaveformExtractor {";
  grep -E 'public static final int DEFAULT_(LOW|PRES|HIGH) = ' "$F/waveform/BandWaveformExtractor.java"; echo "}"; } > "$OUT/stand-in/BandWaveformExtractor.java"
# And the phone's store of settings, which this test never opens.
{ echo "package android.content;"; echo "public interface SharedPreferences {";
  echo "  int getInt(String k, int d); float getFloat(String k, float d); boolean getBoolean(String k, boolean d); Editor edit();";
  echo "  interface Editor { Editor putBoolean(String k, boolean v); void apply(); } }"; } > "$OUT/stand-in/SharedPreferences.java"
{ echo "-nowarn"; echo "-encoding UTF-8"; echo "-d $OUT/classes"; printf -- '-cp "%s"\n' "$GSON"; } > "$OUT/args"
printf -- '-cp "%s;%s"\n' "$OUT/classes" "$GSON" > "$OUT/runargs"
javac @"$OUT/args" tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  "$OUT/stand-in/SharedPreferences.java" "$OUT/stand-in/BandWaveformExtractor.java" \
  studiokit/src/main/java/com/fadcam/ui/faditor/Studio.java app/src/main/java/cc/joycreator/tape/PeakLine.java app/src/main/java/cc/joycreator/tape/TapeGrowth.java \
  app/src/main/java/cc/joycreator/tape/TapeLook.java $F/model/BandedWaveformData.java $F/waveform/BandEnvelopeShaper.java \
  $F/waveform/ShapedTape.java $F/waveform/TapeWaveformStyle.java tools/jvm-harness/TapeLookTest.java || exit 1
[ -f "$OUT/classes/TapeLookTest.class" ] || { echo "no TapeLookTest class: the compile did not run"; exit 1; }
java @"$OUT/runargs" TapeLookTest
