#!/usr/bin/env bash
# TakeTimesTest - AUD-rec: a take's clock and its pauses, when a sound was heard, one 0 for pictures and sound.
# Usage:  bash tools/jvm-harness/run-taketimes.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-taketimes
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath tools/jvm-harness/stubs $(find tools/jvm-harness/stubs-taketimes -name '*.java') tools/jvm-harness/stubs/com/fadcam/FLog.java app/src/main/java/com/fadcam/media/SoundFeed.java app/src/main/java/com/fadcam/media/SoundTally.java app/src/main/java/com/fadcam/media/SoundQueue.java app/src/main/java/com/fadcam/media/EncoderOut.java app/src/main/java/com/fadcam/media/TakeClock.java \
  app/src/main/java/com/fadcam/media/HeardClock.java app/src/main/java/com/fadcam/media/TakeZero.java tools/jvm-harness/TakeTimesTest.java || exit 1
java -cp "$OUT" com.fadcam.media.TakeTimesTest || exit 1
# RecordingClock, the screen recorder's; CLOCK=<another RecordingClock.java> tries an older one.
CLOCK="${CLOCK:-app/src/main/java/com/fadcam/fadrec/encoding/RecordingClock.java}"
mkdir -p "$OUT/clock"
javac -nowarn -encoding UTF-8 -d "$OUT/clock" -cp "$OUT" \
  tools/jvm-harness/stubs/com/fadcam/FLog.java $(find tools/jvm-harness/stubs-taketimes -name '*.java') "$CLOCK" tools/jvm-harness/RecordingClockTest.java 2>&1 | grep -v "^Note" ; [ -f "$OUT/clock/com/fadcam/fadrec/encoding/RecordingClockTest.class" ] || exit 1
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*) SEP=";";; esac
java -cp "$OUT/clock$SEP$OUT" com.fadcam.fadrec.encoding.RecordingClockTest || exit 1
