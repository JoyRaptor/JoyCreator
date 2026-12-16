#!/usr/bin/env bash
# TickPlanTest: STU-8m, a VisLab look's memory (particles, echo trails) is a function of the timeline time: scrub, play and export agree.
#   bash tools/jvm-harness/run-tickplan.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-tickplan
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/vislab/gl/TickPlan.java \
  tools/jvm-harness/TickPlanTest.java || exit 1
[ -f "$OUT/TickPlanTest.class" ] || { echo "no TickPlanTest class - the compile did not run"; exit 1; }
java -cp "$OUT" TickPlanTest
rc=$?; rm -rf "$OUT"; exit $rc
