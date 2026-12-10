#!/usr/bin/env bash
# Studio export: "5.1 surround sound" (W1-P019) - up-mix matrices run for real, wiring by source checks.
# See SurroundTest.java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-surround
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/export/SurroundUpmix.java \
  tools/jvm-harness/SurroundTest.java || exit 1
java -cp "$OUT" SurroundTest
