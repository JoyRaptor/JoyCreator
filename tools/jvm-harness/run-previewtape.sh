#!/usr/bin/env bash
# PreviewTapeTest: VOX-3c/d, a clean-up preview's Before and After tapes on one scale, and the run-time maths.
#   bash tools/jvm-harness/run-previewtape.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-previewtape
F=app/src/main/java/com/fadcam/ui/faditor
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/cc/joycreator/tape/PeakLine.java app/src/main/java/cc/joycreator/tape/TapeGrowth.java $F/model/BandedWaveformData.java $F/waveform/BandEnvelopeShaper.java $F/waveform/ShapedTape.java \
  $F/tools/sound/PreviewTape.java $F/tools/sound/RunTime.java $F/tools/sound/DragRule.java tools/jvm-harness/PreviewTapeTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.tools.sound.PreviewTapeTest
