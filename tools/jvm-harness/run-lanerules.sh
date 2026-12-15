#!/usr/bin/env bash
# LaneRulesTest: STU-8 C-2, the lane buttons may not put an object on an occupied stretch of a lane.
#   bash tools/jvm-harness/run-lanerules.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-lanerules
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/LaneRules.java \
  tools/jvm-harness/LaneRulesTest.java || exit 1
[ -f "$OUT/LaneRulesTest.class" ] || { echo "no LaneRulesTest class - the compile did not run"; exit 1; }
java -cp "$OUT" LaneRulesTest
