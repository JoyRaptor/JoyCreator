#!/usr/bin/env bash
# TapeGrowthTest: STU-tapefirst, a long sound's tape while it is read: which stretch comes next, what is drawn, and the whole.
#   bash tools/jvm-harness/run-tapegrowth.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-tapegrowth
F=app/src/main/java/com/fadcam/ui/faditor
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/cc/joycreator/tape/PeakLine.java app/src/main/java/cc/joycreator/tape/TapeGrowth.java \
  $F/model/BandedWaveformData.java $F/waveform/BandEnvelopeShaper.java $F/waveform/ShapedTape.java \
  tools/jvm-harness/TapeGrowthTest.java || exit 1
java -cp "$OUT" TapeGrowthTest