#!/usr/bin/env bash
# ExportRetryTest: a half file that will not go, a phone full before an export's second try (STU-exportretry). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-exportretry
rm -rf "$OUT"; mkdir -p "$OUT"
D=app/src/main/java/com/fadcam/ui/faditor/export
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $D/ExportFailureCause.java $D/ExportSpace.java $D/HalfFile.java \
  tools/jvm-harness/ExportRetryTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.export.ExportRetryTest
rc=$?; rm -rf "$OUT"; exit $rc
