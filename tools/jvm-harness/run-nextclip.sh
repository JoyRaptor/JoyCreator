#!/usr/bin/env bash
# NextClipClockTest: the clip after a dissolve or a cut runs before its turn and takes over in step (AUD-live2).
#   bash tools/jvm-harness/run-nextclip.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-nextclip
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/model/SpeedSpan.java \
  app/src/main/java/com/fadcam/ui/faditor/player/NextClipClock.java \
  tools/jvm-harness/NextClipClockTest.java || exit 1
[ -f "$OUT/NextClipClockTest.class" ] || { echo "no NextClipClockTest class - the compile did not run"; exit 1; }
java -cp "$OUT" NextClipClockTest
