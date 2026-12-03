#!/usr/bin/env bash
# SpriteKeysTest: the sprite editor's keyboard map, off device. Usage: bash tools/jvm-harness/run-sprite-keys.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-sprite-keys
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteKeys.java \
  tools/jvm-harness/SpriteKeysTest.java || exit 1
java -cp "$OUT" SpriteKeysTest
