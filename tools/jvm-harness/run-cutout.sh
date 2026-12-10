#!/usr/bin/env bash
# CutOutTest: Joybot's cut-out (a picture's plain background taken away), off device. Usage: bash tools/jvm-harness/run-cutout.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-cutout
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/CutOut.java \
  tools/jvm-harness/CutOutTest.java || exit 1
java -cp "$OUT" CutOutTest
