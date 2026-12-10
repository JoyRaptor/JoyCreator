#!/usr/bin/env bash
# SoundDrawerTest: AUD-1 sound drawer (picker families, empty state, tabs from source).
#   bash tools/jvm-harness/run-sounddrawer.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-sounddrawer
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/tools/sound/SoundEffectCatalog.java \
  app/src/main/java/com/fadcam/ui/faditor/model/PanShape.java \
  tools/jvm-harness/SoundDrawerTest.java || exit 1
[ -f "$OUT/SoundDrawerTest.class" ] || { echo "no SoundDrawerTest class — the compile did not run"; exit 1; }
java -cp "$OUT" SoundDrawerTest
