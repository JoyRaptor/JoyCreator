#!/usr/bin/env bash
# SliceTargetTest: STU-8q, the dotted cut line marks the object the Cut button would cut.
#   bash tools/jvm-harness/run-slicetarget.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-slicetarget
mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/timeline/SliceTarget.java \
  tools/jvm-harness/SliceTargetTest.java || exit 1
[ -f "$OUT/SliceTargetTest.class" ] || { echo "no SliceTargetTest class - the compile did not run"; exit 1; }
java -cp "$OUT" SliceTargetTest
