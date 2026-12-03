#!/usr/bin/env bash
# CellNamingTest: bulk cell naming (from clips, copy to other sheets), off device.
# Usage: bash tools/jvm-harness/run-cellnaming.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-cellnaming
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/sprite/CellNaming.java \
  tools/jvm-harness/CellNamingTest.java || exit 1
java -cp "$OUT" CellNamingTest
