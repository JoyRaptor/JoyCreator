#!/usr/bin/env bash
# SpriteScrubTest: the owner's 12-05 SpriteLab report (opens on Grid and slicing, number pills
# scrub smoothly in both axes and never lose the finger, wallpaper behind the sheet). Pure Java.
# Usage:  bash tools/jvm-harness/run-spritescrub.sh [source-root]
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-spritescrub
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/sprite/ValueScrub.java \
  tools/jvm-harness/SpriteScrubTest.java || exit 1
[ -f "$OUT/SpriteScrubTest.class" ] || { echo "no class file - the compile did not run"; exit 1; }
java -cp "$OUT" SpriteScrubTest "$@"
