#!/usr/bin/env bash
# ClipGifTest (W1-P057): a SpriteLab clip as a moving GIF in the chip's order and timing, and
# the GIF round trip (frames, delays, loop, see-through). Pure Java.
# Usage:  bash tools/jvm-harness/run-clipgif.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-clipgif
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  studiokit/src/main/java/com/fadcam/ui/faditor/keyframe/Easing.java \
  app/src/main/java/com/fadcam/ui/faditor/sprite/SequenceTiming.java \
  app/src/main/java/com/fadcam/ui/faditor/sprite/ClipGifPlan.java \
  app/src/main/java/com/fadcam/ui/faditor/gif/GifEncoder.java \
  app/src/main/java/com/fadcam/ui/faditor/gif/GifDecoder.java \
  app/src/main/java/com/fadcam/ui/faditor/gif/GifData.java \
  tools/jvm-harness/ClipGifTest.java || exit 1
[ -f "$OUT/ClipGifTest.class" ] || { echo "no class file - the compile did not run"; exit 1; }
java -cp "$OUT" ClipGifTest "$@"
