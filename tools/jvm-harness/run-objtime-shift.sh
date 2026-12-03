#!/usr/bin/env bash
# Whole-span move maths for the Studio object time-scrubber (text, sprite, visualizer).
set -e
cd "$(dirname "$0")/../.."
OUT=tools/jvm-harness/out-objtime-shift
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/move/ObjectTimeShift.java \
  tools/jvm-harness/ObjectTimeShiftTest.java
java -cp "$OUT" ObjectTimeShiftTest
