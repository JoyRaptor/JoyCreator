#!/usr/bin/env bash
# ThumbPickTest: STU-8r, each piece of a cut clip shows its own first frame in the reorder window.
#   bash tools/jvm-harness/run-thumbpick.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-thumbpick
mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/timeline/ThumbPick.java \
  tools/jvm-harness/ThumbPickTest.java || exit 1
[ -f "$OUT/ThumbPickTest.class" ] || { echo "no ThumbPickTest class - the compile did not run"; exit 1; }
java -cp "$OUT" ThumbPickTest
