#!/usr/bin/env bash
# Before/after thumbnails on a Joybot result card (BOT-4 M6): the moment-picking logic, off device.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-beforeafter
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/DrawingFacts.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ProjectFacts.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/BeforeAfter.java \
  tools/jvm-harness/BeforeAfterTest.java || exit 1
java -cp "$OUT" BeforeAfterTest
