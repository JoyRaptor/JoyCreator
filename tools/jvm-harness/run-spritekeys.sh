#!/usr/bin/env bash
# SpriteLab keyboard shortcuts (SPRITELAB_PARITY): the key map, then a source check that the editor uses it.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-spritekeys
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteKeys.java tools/jvm-harness/SpriteKeysTest.java || exit 1
java -cp "$OUT" SpriteKeysTest || exit 1
grep -q "SpriteKeys.map" app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java \
  || { echo "FAIL: the sprite editor does not use SpriteKeys"; exit 1; }
echo "spritekeys: source check pass"
