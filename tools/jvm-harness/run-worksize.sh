#!/usr/bin/env bash
# PreviewWorkSizeTest (STU-6a round 3): a playing effect chain works at the size the frame is
# shown at; paused frames, readbacks and the export keep the source's size. Pure Java.
# Usage:  bash tools/jvm-harness/run-worksize.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-worksize
rm -rf tools/jvm-harness/out-worksize; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/compositor/PreviewWorkSize.java \
  tools/jvm-harness/worksize/com/fadcam/ui/faditor/compositor/PreviewWorkSizeProbe.java \
  tools/jvm-harness/PreviewWorkSizeTest.java || exit 1
java -cp "$OUT" PreviewWorkSizeTest
