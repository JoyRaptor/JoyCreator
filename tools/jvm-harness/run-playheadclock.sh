#!/usr/bin/env bash
# PlayheadClockTest: W1-P004 the smooth playhead that live takes (puppet, face, Perform pop-up) are written against.
#   bash tools/jvm-harness/run-playheadclock.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-playheadclock
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/PlayheadClock.java \
  tools/jvm-harness/PlayheadClockTest.java || exit 1
[ -f "$OUT/PlayheadClockTest.class" ] || { echo "no PlayheadClockTest class — the compile did not run"; exit 1; }
java -cp "$OUT" PlayheadClockTest
