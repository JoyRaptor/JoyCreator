#!/usr/bin/env bash
# PlayingSeekTest: STU-pipwaits, a playing picture-in-picture is sent once and left to load, mended at a growing pause, and waits
# when it is ahead of the playhead.
#   bash tools/jvm-harness/run-playingseek.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-playingseek
rm -rf tools/jvm-harness/out-playingseek; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/SpeedSpan.java \
  app/src/main/java/com/fadcam/ui/faditor/compositor/PlayingSeek.java \
  tools/jvm-harness/PlayingSeekTest.java || exit 1
[ -f "$OUT/PlayingSeekTest.class" ] || { echo "no PlayingSeekTest class - the compile did not run"; exit 1; }
java -cp "$OUT" PlayingSeekTest
