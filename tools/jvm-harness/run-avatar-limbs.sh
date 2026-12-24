#!/usr/bin/env bash
# LimbOpsTest: the limb card's edits (copy, flip, hose, walking, riders, named pins). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-limbs.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-limbs
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/PinName.java \
  app/src/main/java/cc/joycreator/avatar/file/LimbOps.java \
  tools/jvm-harness/LimbOpsTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" LimbOpsTest
