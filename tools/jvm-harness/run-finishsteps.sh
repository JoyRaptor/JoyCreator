#!/usr/bin/env bash
# FinishingStepsTest: STU-8k, each step after the encoder has its own line and "done" comes before the prune.
#   bash tools/jvm-harness/run-finishsteps.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-finishsteps
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/export/FinishingSteps.java \
  app/src/main/java/com/fadcam/ui/faditor/export/CachePrune.java \
  tools/jvm-harness/FinishingStepsTest.java || exit 1
[ -f "$OUT/FinishingStepsTest.class" ] || { echo "no FinishingStepsTest class - the compile did not run"; exit 1; }
java -cp "$OUT" FinishingStepsTest
rc=$?; rm -rf "$OUT"; exit $rc
