#!/usr/bin/env bash
# BlendRestTest: STU-8d, a film that stops inside a blend rests on the blend moment on screen; play goes on from there.
#   bash tools/jvm-harness/run-blendrest.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-blendrest
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/player/BlendRest.java \
  tools/jvm-harness/BlendRestTest.java || exit 1
[ -f "$OUT/BlendRestTest.class" ] || { echo "no BlendRestTest class - the compile did not run"; exit 1; }
java -cp "$OUT" BlendRestTest
