#!/usr/bin/env bash
# JoybotLanguageTest: which language Joybot talks in and the line it adds to the AI's instructions (P074), off device.
# Pure Java; compiles in seconds, never touches Gradle.
#
# Usage:  bash tools/jvm-harness/run-language.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-language
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/JoybotLanguageWords.java \
  tools/jvm-harness/JoybotLanguageTest.java || exit 1
java -cp "$OUT" JoybotLanguageTest
