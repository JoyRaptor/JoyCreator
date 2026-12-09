#!/usr/bin/env bash
# DeadExportTest (STU-1n): a dead :export process ends the export in plain words. Pure Java + source checks.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-deadexport
rm -rf tools/jvm-harness/out-deadexport; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/export/DeadExportRule.java \
  tools/jvm-harness/DeadExportTest.java || exit 1
java -cp "$OUT" DeadExportTest
