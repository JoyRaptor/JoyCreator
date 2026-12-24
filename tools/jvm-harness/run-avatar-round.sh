#!/usr/bin/env bash
# RoundShapeTest: the round shape per layer (PARITY row 21). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-round.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-round
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/PartOps.java app/src/main/java/cc/joycreator/avatar/file/StarterOps.java \
  app/src/main/java/cc/joycreator/avatar/file/RoundShape.java \
  tools/jvm-harness/RoundShapeTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" RoundShapeTest
