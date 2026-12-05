#!/usr/bin/env bash
# AngleOpsTest: Set up's head angles (PARITY row 6): move the dots, copy / remove an angle, tip, size, mirror. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-angles.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-angles
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/Marks.java \
  app/src/main/java/cc/joycreator/avatar/file/BodyAngles.java \
  app/src/main/java/cc/joycreator/avatar/file/AngleOps.java \
  tools/jvm-harness/AngleOpsTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" AngleOpsTest
