#!/usr/bin/env bash
# VL-c / review V4: the plan of the phone bench SpriteSpeedBenchActivity (app/src/debug V4BenchJudge) on the pure
# SpriteClock. Must pass as built, and must FAIL with the old clock planted (SpriteClock.benchFaultOldTicks).
# Usage:  bash tools/jvm-harness/run-sprite-v4bench.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-sprite-v4bench
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/waveform/Fft.java \
  app/src/main/java/com/fadcam/vislab/gl/SpriteClock.java \
  app/src/main/java/com/fadcam/vislab/audio/Features.java \
  app/src/main/java/com/fadcam/vislab/audio/OnsetDetector.java \
  app/src/main/java/com/fadcam/vislab/audio/FeatureExtractor.java \
  app/src/main/java/com/fadcam/vislab/audio/SpectrumAnalyzer.java \
  app/src/main/java/com/fadcam/vislab/audio/Land.java \
  app/src/main/java/com/fadcam/vislab/audio/HitCounts.java \
  app/src/main/java/com/fadcam/vislab/audio/SongMap.java \
  app/src/debug/java/com/fadcam/vislab/studio/V4BenchJudge.java \
  tools/jvm-harness/SpriteV4BenchTest.java || exit 1
rc=0
java -cp "$OUT" SpriteV4BenchTest || rc=1
echo "--- with the old clock planted (must fail) ---"
if java -cp "$OUT" SpriteV4BenchTest fault; then
  echo "FAIL the planted fault went unseen"; rc=1
else
  echo "PASS the planted fault is seen"
fi
exit $rc
