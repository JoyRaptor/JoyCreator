#!/usr/bin/env bash
# LidsTest: Eyelids by code. Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-lids.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-lids
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/solve/Pics.java \
  app/src/main/java/cc/joycreator/avatar/file/Lids.java \
  tools/jvm-harness/LidsTest.java || exit 1
java -cp "$OUT" LidsTest
