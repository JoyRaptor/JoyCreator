#!/usr/bin/env bash
# StreamTest: streams (PARITY row 20). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-stream.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-stream
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Stream.java \
  tools/jvm-harness/StreamTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" StreamTest
