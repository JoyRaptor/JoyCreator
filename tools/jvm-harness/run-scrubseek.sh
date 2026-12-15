#!/usr/bin/env bash
# ScrubSeekTest: STU-8c, a slow or resting finger gets the exact frame while it scrubs; the last position is always exact.
#   bash tools/jvm-harness/run-scrubseek.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-scrubseek
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/player/ScrubSeek.java \
  tools/jvm-harness/ScrubSeekTest.java || exit 1
[ -f "$OUT/ScrubSeekTest.class" ] || { echo "no ScrubSeekTest class - the compile did not run"; exit 1; }
java -cp "$OUT" ScrubSeekTest
