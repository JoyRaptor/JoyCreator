#!/usr/bin/env bash
# BOT-4 M6: before/after thumbnails on a result card. Plain javac, no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-beforeafter.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -sourcepath tools/jvm-harness/stubs -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/BeforeAfter.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ProjectFacts.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/DrawingFacts.java \
  tools/jvm-harness/BeforeAfterTest.java || exit 1
java -cp "$OUT" BeforeAfterTest
