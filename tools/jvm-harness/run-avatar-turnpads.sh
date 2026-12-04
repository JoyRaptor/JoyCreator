#!/usr/bin/env bash
# TurnPadsTest: the extra turn pads and Turn right round of the Perform panel, read from a tree. Pure Java; no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-turnpads
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/TurnPads.java \
  tools/jvm-harness/TurnPadsTest.java || exit 1
java -cp "$OUT" TurnPadsTest
