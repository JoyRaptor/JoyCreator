#!/usr/bin/env bash
# BodyAnglesTest: the body's own angles and Follows the head (PARITY row 33). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-bodyangles.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-bodyangles
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/BodyAngles.java \
  tools/jvm-harness/BodyAnglesTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" BodyAnglesTest
