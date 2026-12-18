#!/usr/bin/env bash
# MovePlanTest: STU-8v, the merged Move tab's rules (lane hop and insert, flags, Full length, line up, nearest).
#   bash tools/jvm-harness/run-moveplan.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-moveplan
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/LaneRules.java \
  app/src/main/java/com/fadcam/ui/faditor/model/SplitPoint.java \
  app/src/main/java/com/fadcam/ui/faditor/model/ItemOps.java \
  app/src/main/java/com/fadcam/ui/faditor/model/MovePlan.java \
  tools/jvm-harness/MovePlanTest.java || exit 1
[ -f "$OUT/MovePlanTest.class" ] || { echo "no MovePlanTest class - the compile did not run"; exit 1; }
java -cp "$OUT" MovePlanTest
