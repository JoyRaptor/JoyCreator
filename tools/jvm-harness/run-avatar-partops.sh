#!/usr/bin/env bash
# PartOpsTest: Arrange and Set up edits of a part (in front/behind/half, masks, carried by, looks, mirror). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-partops.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-partops
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/PartOps.java app/src/main/java/cc/joycreator/avatar/file/StarterOps.java \
  tools/jvm-harness/PartOpsTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" PartOpsTest
