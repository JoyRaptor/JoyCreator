#!/usr/bin/env bash
# StillFramesTest: item 43, the room redraws a view only when what it shows changed; the quiet rings' place on the GPU stage.
# Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-still.sh   (planted fault: FAULT=everyframe, the old room that redrew every frame)
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-still
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/avatar/ui/Changes.java \
  app/src/main/java/cc/joycreator/avatar/draw/RingPlace.java \
  tools/jvm-harness/StillFramesTest.java || exit 1
java -Dfault="${FAULT:-}" -cp "$OUT" StillFramesTest
