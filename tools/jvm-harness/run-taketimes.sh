#!/usr/bin/env bash
# TakeTimesTest - AUD-rec: a take's clock and its pauses, when a sound was heard, one 0 for pictures and sound.
# Usage:  bash tools/jvm-harness/run-taketimes.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-taketimes
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath tools/jvm-harness/stubs app/src/main/java/com/fadcam/media/TakeClock.java \
  app/src/main/java/com/fadcam/media/HeardClock.java app/src/main/java/com/fadcam/media/TakeZero.java tools/jvm-harness/TakeTimesTest.java || exit 1
java -cp "$OUT" com.fadcam.media.TakeTimesTest || exit 1
