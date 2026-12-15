#!/usr/bin/env bash
# ItemOpsTest: STU-8 C-1, one set of cut and trim maths for a picture-in-picture and a sound clip (owner 12-13).
#   bash tools/jvm-harness/run-itemops.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-itemops
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/SplitPoint.java \
  app/src/main/java/com/fadcam/ui/faditor/model/ItemOps.java \
  tools/jvm-harness/ItemOpsTest.java || exit 1
[ -f "$OUT/ItemOpsTest.class" ] || { echo "no ItemOpsTest class: the compile did not run"; exit 1; }
java -cp "$OUT" ItemOpsTest
