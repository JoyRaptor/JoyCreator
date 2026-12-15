#!/usr/bin/env bash
# LanePickTest: STU-8t, a new object goes into the lane he touched last when it fits, else the nearest free one above.
#   bash tools/jvm-harness/run-lanepick.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-lanepick
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/LaneRules.java \
  app/src/main/java/com/fadcam/ui/faditor/model/LanePick.java \
  tools/jvm-harness/LanePickTest.java || exit 1
[ -f "$OUT/LanePickTest.class" ] || { echo "no LanePickTest class - the compile did not run"; exit 1; }
java -cp "$OUT" LanePickTest
