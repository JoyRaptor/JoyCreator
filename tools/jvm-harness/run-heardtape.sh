#!/usr/bin/env bash
# HeardTapeTest: STU-tapeheard, the tape of a sound as it is heard, over the recording's own: what is replaced, against what it is drawn.
#   bash tools/jvm-harness/run-heardtape.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-heardtape
F=app/src/main/java/com/fadcam/ui/faditor
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/cc/joycreator/tape/PeakLine.java app/src/main/java/cc/joycreator/tape/TapeGrowth.java \
  $F/model/BandedWaveformData.java $F/waveform/BandEnvelopeShaper.java $F/waveform/ShapedTape.java \
  tools/jvm-harness/HeardTapeTest.java || exit 1
java -cp "$OUT" HeardTapeTest
