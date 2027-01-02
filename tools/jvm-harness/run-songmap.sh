#!/usr/bin/env bash
# SongMapTest: the map of a song and the picture looks read it from (Northern Highway), the same live, in Studio and in
# the web pilot (regenerate the pilot's numbers with: node tools/jvm-harness/songmap_parity.mjs).
#   bash tools/jvm-harness/run-songmap.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-songmap
rm -rf tools/jvm-harness/out-songmap; mkdir -p "$OUT"
A=app/src/main/java/com/fadcam/vislab/audio

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/waveform/Fft.java \
  $A/Features.java $A/OnsetDetector.java $A/FeatureExtractor.java $A/SpectrumAnalyzer.java \
  $A/Land.java $A/SongMap.java $A/Score.java $A/MapMaker.java $A/HitCounts.java \
  tools/jvm-harness/SongMapTest.java || exit 1
java -cp "$OUT" com.fadcam.vislab.audio.SongMapTest
rc=$?; rm -rf tools/jvm-harness/out-songmap; exit $rc
