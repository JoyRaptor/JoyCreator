#!/usr/bin/env bash
# GifRoomTest: an export counts room only for the GIF films it still has to make (STU-gifroom). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-gifroom
rm -rf "$OUT"; mkdir -p "$OUT"
D=app/src/main/java/com/fadcam/ui/faditor
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $D/export/ExportSpace.java $D/gif/KeptFilms.java \
  tools/jvm-harness/GifRoomTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.export.GifRoomTest
rc=$?; rm -rf "$OUT"; exit $rc
