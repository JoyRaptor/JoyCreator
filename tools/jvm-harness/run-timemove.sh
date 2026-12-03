#!/usr/bin/env bash
# Move-in-time for sprites, sound and picture-in-picture (TimeMoveController). Plain javac.
# Also re-runs the older shuttle suites so nothing else breaks.
set -e
cd "$(dirname "$0")/../.."
OUT=tools/jvm-harness/out-timemove.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
M=app/src/main/java/com/fadcam/ui/faditor/move
javac -nowarn -encoding UTF-8 -d "$OUT" $M/ObjectTimeMover.java $M/ObjectTimeScrubSession.java \
  $M/TimeMoveController.java tools/jvm-harness/ObjectTimeMoverTest.java \
  tools/jvm-harness/ObjectTimeScrubSessionTest.java tools/jvm-harness/TimeMoveControllerTest.java
java -cp "$OUT" ObjectTimeMoverTest
java -cp "$OUT" ObjectTimeScrubSessionTest
java -cp "$OUT" TimeMoveControllerTest
