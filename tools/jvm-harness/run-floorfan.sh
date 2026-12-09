#!/usr/bin/env bash
# FloorFanTest: hold-to-fan floor words, the arc and the finger's pick (DR2-e). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-floorfan
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  app/src/main/java/com/fadcam/ui/nav/FanGeometry.java \
  tools/jvm-harness/FloorFanTest.java || exit 1
java -cp "$OUT" FloorFanTest
