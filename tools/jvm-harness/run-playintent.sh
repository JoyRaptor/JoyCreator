#!/usr/bin/env bash
# PlayIntentTest: STU-8 B-1 step 1, a pause tap while play is starting pauses; no restart after the user's pause.
#   bash tools/jvm-harness/run-playintent.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-playintent
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/com/fadcam/ui/faditor/player/PlayIntent.java \
  tools/jvm-harness/PlayIntentTest.java || exit 1
[ -f "$OUT/PlayIntentTest.class" ] || { echo "no PlayIntentTest class - the compile did not run"; exit 1; }
java -cp "$OUT" PlayIntentTest
