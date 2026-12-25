#!/usr/bin/env bash
# VideoSheetPlanTest: the arithmetic of a sprite sheet from a video clip (P059). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-videosheet
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/sprite/VideoFramePlan.java \
  app/src/main/java/com/fadcam/ui/faditor/sprite/VideoPick.java \
  app/src/main/java/com/fadcam/ui/faditor/sprite/CornerKey.java \
  tools/jvm-harness/VideoSheetPlanTest.java || exit 1
java -cp "$OUT" VideoSheetPlanTest
