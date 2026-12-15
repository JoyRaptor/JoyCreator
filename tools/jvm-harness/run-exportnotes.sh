#!/usr/bin/env bash
# ExportNotesTest: STU-8i, an export that leaves something out or draws it more simply says so (notes cross the process as one String).
#   bash tools/jvm-harness/run-exportnotes.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-exportnotes
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/export/ExportNotes.java \
  tools/jvm-harness/ExportNotesTest.java || exit 1
[ -f "$OUT/ExportNotesTest.class" ] || { echo "no ExportNotesTest class - the compile did not run"; exit 1; }
java -cp "$OUT" ExportNotesTest
rc=$?; rm -rf "$OUT"; exit $rc
