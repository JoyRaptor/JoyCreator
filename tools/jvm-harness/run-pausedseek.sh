#!/usr/bin/env bash
# PausedSeekTest: STU-8 B-2, a paused picture-in-picture follows the playhead frame by frame, and is not asked the
# same thing on every tick.
#   bash tools/jvm-harness/run-pausedseek.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-pausedseek
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/compositor/PausedSeek.java \
  tools/jvm-harness/PausedSeekTest.java || exit 1
[ -f "$OUT/PausedSeekTest.class" ] || { echo "no PausedSeekTest class - the compile did not run"; exit 1; }
java -cp "$OUT" PausedSeekTest
