#!/usr/bin/env bash
# W1-P020 "Export stems": one sound file per sound lane plus the film's own sound, each the whole timeline long.
# Runs the real StemPlan (pure Java) and source checks on the dialog, service and audio-only composition.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-stems
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/export/StemPlan.java \
  tools/jvm-harness/StemsTest.java || exit 1
java -cp "$OUT" StemsTest
