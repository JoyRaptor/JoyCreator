#!/usr/bin/env bash
# VisLab V2: the export's GPU route places a look exactly where the Canvas route drew it.
# Usage:  bash tools/jvm-harness/run-lookquad.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-lookquad
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/export/LookQuad.java \
  tools/jvm-harness/LookQuadTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.export.LookQuadTest
