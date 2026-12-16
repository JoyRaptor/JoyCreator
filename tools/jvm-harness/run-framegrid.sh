#!/usr/bin/env bash
# FrameGridTest: STU-8c, frames by deep zoom: the zoom reaches finger-wide frames, a frame line shows its own frame
# through the editor's seek sum at any speed, a slow finger walks frame by frame.
#   bash tools/jvm-harness/run-framegrid.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-framegrid
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/timeline/FrameGrid.java \
  app/src/main/java/com/fadcam/ui/faditor/timeline/PlayheadCatch.java \
  tools/jvm-harness/FrameGridTest.java || exit 1
[ -f "$OUT/FrameGridTest.class" ] || { echo "no FrameGridTest class: the compile did not run"; exit 1; }
java -cp "$OUT" FrameGridTest
