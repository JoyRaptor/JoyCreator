#!/usr/bin/env bash
# STU-1n: an export whose process died is told as "did not finish" with Retry, not "Exporting" forever.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-exportdeath
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/export/ExportLiveness.java \
  tools/jvm-harness/ExportDeathTest.java || exit 1
java -cp "$OUT" ExportDeathTest
