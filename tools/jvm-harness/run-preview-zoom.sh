#!/usr/bin/env bash
# PreviewZoomTest: the sprite editor preview's zoom and pan maths, off device.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-preview-zoom
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/sprite/PreviewZoom.java \
  tools/jvm-harness/PreviewZoomTest.java 2>&1 | tee /tmp/pz.out; [ "${PIPESTATUS[0]}" = 0 ] || exit 1
java -cp "$OUT" PreviewZoomTest
