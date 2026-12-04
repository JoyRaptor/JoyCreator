#!/usr/bin/env bash
# SourceRailTest: Bake rail chips, all / none / range select. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-source-rail
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/sprite/SourceRail.java \
  tools/jvm-harness/SourceRailTest.java || exit 1
java -cp "$OUT" SourceRailTest
