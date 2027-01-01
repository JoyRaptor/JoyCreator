#!/usr/bin/env bash
# HalfTapeTest: STU-tapebehind, what is read of a long sound's tape so far is kept through a close and a kill.
#   bash tools/jvm-harness/run-halftape.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-halftape
F=app/src/main/java/com/fadcam/ui/faditor
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/cc/joycreator/tape/PeakLine.java app/src/main/java/cc/joycreator/tape/TapeGrowth.java app/src/main/java/cc/joycreator/tape/HalfTape.java \
  $F/model/BandedWaveformData.java $F/waveform/BandEnvelopeShaper.java $F/waveform/ShapedTape.java \
  tools/jvm-harness/HalfTapeTest.java || exit 1
java -cp "$OUT" HalfTapeTest