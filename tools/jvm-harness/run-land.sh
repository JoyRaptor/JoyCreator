#!/usr/bin/env bash
# LandTest: the land a song makes for the looks that roll past (Northern Lights), the same live, in Studio and in the
# web pilot (regenerate the pilot's numbers with: node tools/jvm-harness/land_parity.mjs).
#   bash tools/jvm-harness/run-land.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-land
rm -rf "$OUT"; mkdir -p "$OUT"
A=app/src/main/java/com/fadcam/vislab/audio

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/waveform/Fft.java \
  $A/Features.java $A/OnsetDetector.java $A/FeatureExtractor.java $A/SpectrumAnalyzer.java \
  $A/Land.java $A/SongMap.java $A/Score.java $A/HitCounts.java \
  tools/jvm-harness/LandTest.java || exit 1
java -cp "$OUT" com.fadcam.vislab.audio.LandTest
rc=$?; rm -rf "$OUT"; exit $rc
