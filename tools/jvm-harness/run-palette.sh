#!/usr/bin/env bash
# PaletteRankTest: the lobby search palette's matching and ranking (DR2-e). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-palette
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/library/Find.java \
  app/src/main/java/com/fadcam/ui/nav/NavTarget.java \
  app/src/main/java/com/fadcam/ui/nav/PaletteEntry.java \
  app/src/main/java/com/fadcam/ui/nav/PaletteRank.java \
  tools/jvm-harness/PaletteRankTest.java || exit 1
java -cp "$OUT" PaletteRankTest
