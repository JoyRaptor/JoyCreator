#!/usr/bin/env bash
# ExportDeathTest (STU-1n): when a silently dead export process counts as failed. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-exportdeath
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/export/ExportDeathCheck.java \
  app/src/main/java/com/fadcam/ui/faditor/export/ExportFailureCause.java \
  tools/jvm-harness/ExportDeathTest.java || exit 1
java -cp "$OUT" ExportDeathTest
