#!/usr/bin/env bash
# PreviewZoomTest: the sprite editor preview zoom, off device. Usage: bash tools/jvm-harness/run-previewzoom.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-previewzoom
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/sprite/PreviewZoom.java \
  tools/jvm-harness/PreviewZoomTest.java || exit 1
java -cp "$OUT" PreviewZoomTest
