#!/usr/bin/env bash
# ToneTest: colour sets (PARITY row 14). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-tone.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-tone
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Tone.java \
  tools/jvm-harness/ToneTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" ToneTest
