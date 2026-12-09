#!/usr/bin/env bash
# LipCalibrationTest: Avatar Studio's lip calibration (P048): say Ah, Ee, Oo, Ss and the mouth shapes match that voice.
# Pure Java plus the PC stand-in for org.json; no Gradle. Also re-runs the standard analyser's own test.
#
# Usage:  bash tools/jvm-harness/run-avatar-lipcal.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-lipcal
rm -rf "$OUT"; mkdir -p "$OUT"

# androidx.annotation is only an annotation: a stub keeps this free of the Android jars
mkdir -p "$OUT/stub/androidx/annotation"
echo 'package androidx.annotation; import java.lang.annotation.*; @Retention(RetentionPolicy.CLASS) public @interface Nullable {}' > "$OUT/stub/androidx/annotation/Nullable.java"
echo 'package androidx.annotation; import java.lang.annotation.*; @Retention(RetentionPolicy.CLASS) public @interface NonNull {}' > "$OUT/stub/androidx/annotation/NonNull.java"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  "$OUT"/stub/androidx/annotation/*.java \
  app/src/main/java/com/fadcam/ui/faditor/avatar/SpectralVisemeAnalyzer.java \
  app/src/main/java/cc/joycreator/avatar/perform/LipProfile.java \
  app/src/main/java/cc/joycreator/avatar/perform/LipCalibrator.java \
  tools/jvm-harness/LipCalibrationTest.java \
  tools/jvm-harness/SpectralVisemeAnalyzerTest.java || exit 1
java -cp "$OUT" SpectralVisemeAnalyzerTest || exit 1
java -cp "$OUT" LipCalibrationTest
