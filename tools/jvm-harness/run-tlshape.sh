#!/usr/bin/env bash
# TX-i / W1-P039: a picture's outline as VisLab particle birthplaces (TlShapeTest) + the wiring checks.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-tlshape
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/cc/joycreator/textlab/TlShape.java tools/jvm-harness/TlShapeTest.java || exit 1
java -cp "$OUT" TlShapeTest || exit 1
V=app/src/main/java/com/fadcam/vislab
grep -q '"Picture outline"' app/src/main/assets/vislab/types.json || { echo "FAIL: Particles has no Picture outline choice"; exit 1; }
grep -q 'uShape' app/src/main/assets/vislab/shaders/particles_sim.frag || { echo "FAIL: the particle sim never reads the shape"; exit 1; }
grep -q 'TlShape.emitter' $V/gl/ShapeEmitters.java && grep -q 'shapeTexture(L)' $V/gl/LivingLayers.java || { echo "FAIL: the renderer never builds the shape"; exit 1; }
grep -q 'TlShape.distanceFromCoverage' app/src/main/java/cc/joycreator/textlab/TlGlyphs.java || { echo "FAIL: TextLab keeps its own copy of the outline maths"; exit 1; }
echo "ok   choice, sim, renderer and TextLab share one outline helper"
