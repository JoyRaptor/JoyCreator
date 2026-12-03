#!/usr/bin/env bash
# Job 17: sprite frames per particle age, and rendering a particle loop to a sheet's frame times.
# Usage:  bash tools/jvm-harness/run-particle-sprite.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-particle-sprite
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  app/src/main/java/com/fadcam/vislab/gl/SpriteClock.java \
  app/src/main/java/com/fadcam/vislab/gl/ParticleSpriteFrames.java \
  app/src/main/java/com/fadcam/vislab/gl/SheetRenderPlan.java \
  tools/jvm-harness/ParticleSpriteTest.java || exit 1
java -cp "$OUT" ParticleSpriteTest
