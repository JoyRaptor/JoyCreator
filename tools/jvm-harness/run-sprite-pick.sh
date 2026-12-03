#!/usr/bin/env bash
# SpritePickTest: the Bg-key picker reads the pixel you see after a reorder or nudge. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-sprite-pick
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/sprite/SpritePick.java \
  tools/jvm-harness/SpritePickTest.java || exit 1
java -cp "$OUT" SpritePickTest
