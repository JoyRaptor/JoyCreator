#!/usr/bin/env bash
# ShapeOpsTest: Set up's named shapes (PARITY row 16): pins around it, add / remove a shape, how far, bouncy, handles, posing. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-shapes.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-shapes
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Reshape.java \
  app/src/main/java/cc/joycreator/avatar/file/ShapeOps.java \
  tools/jvm-harness/ShapeOpsTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" ShapeOpsTest
