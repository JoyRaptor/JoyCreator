#!/usr/bin/env bash
# TwoListensTest: hidden ums on the words a phone really wrote. Pure Java, seconds.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-twolistens
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/Fillers.java \
  app/src/main/java/com/fadcam/ui/faditor/transcript/TranscriptWord.java \
  app/src/main/java/com/fadcam/ui/faditor/transcript/TwoListens.java \
  tools/jvm-harness/TwoListensTest.java || exit 1
java -cp "$OUT" TwoListensTest
