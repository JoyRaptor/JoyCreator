#!/usr/bin/env bash
# SlideOfflineTest: a slide asks no server for anything. Off device, pure Java (the real WebView: OutsideWorldTest).
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-slideoffline
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/slides/SlideOffline.java \
  app/src/main/java/com/fadcam/ui/faditor/slides/SlideContract.java \
  app/src/main/java/com/fadcam/ui/faditor/slides/SlideDesigns.java \
  tools/jvm-harness/SlideOfflineTest.java || exit 1
java -cp "$OUT" SlideOfflineTest
