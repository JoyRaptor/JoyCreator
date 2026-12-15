#!/usr/bin/env bash
# PausedFrameTest: STU-8c, a paused film rests on the frame on screen; picture, exact seek and one-frame export agree.
#   bash tools/jvm-harness/run-pausedframe.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-pausedframe
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/player/PausedFrame.java \
  tools/jvm-harness/PausedFrameTest.java || exit 1
[ -f "$OUT/PausedFrameTest.class" ] || { echo "no PausedFrameTest class - the compile did not run"; exit 1; }
java -cp "$OUT" PausedFrameTest
