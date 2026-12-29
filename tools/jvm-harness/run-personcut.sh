#!/usr/bin/env bash
# PersonCutTest: who is meant in a photo, that person cut out, hearts and stars round them (P110), off device.
# Usage: bash tools/jvm-harness/run-personcut.sh [picture.png]
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-personcut
rm -rf tools/jvm-harness/out-personcut; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/PersonCut.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/AroundPerson.java \
  tools/jvm-harness/PersonCutTest.java || exit 1
java -cp "$OUT" PersonCutTest "$@"
