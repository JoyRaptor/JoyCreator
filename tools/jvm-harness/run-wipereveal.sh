#!/usr/bin/env bash
# STU-5m: the editor's wipe shows the new clip where the export's wipe shader does (WipeRevealTest).
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-wipereveal
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/player/WipeReveal.java \
  tools/jvm-harness/WipeRevealTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/faditor/player/WipeRevealTest.class" ] || { echo "the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.faditor.player.WipeRevealTest
