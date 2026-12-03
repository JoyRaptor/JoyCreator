#!/usr/bin/env bash
# CellNamerTest: sprite bulk naming (from clips, copy to other sheets), off device.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-cell-namer
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/sprite/CellNamer.java \
  tools/jvm-harness/CellNamerTest.java || exit 1
java -cp "$OUT" CellNamerTest
