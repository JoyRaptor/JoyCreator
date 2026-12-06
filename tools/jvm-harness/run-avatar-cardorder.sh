#!/usr/bin/env bash
# CardOrderTest: Set up cards in the pilot's order, the sub-part row follows the part in hand, the pad's diamonds (parity items 22-25).
# Usage:  bash tools/jvm-harness/run-avatar-cardorder.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-cardorder
rm -rf "$OUT"; mkdir -p "$OUT"
SRC="tools/jvm-harness/stubs/android/util/Log.java $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java')
  app/src/main/java/cc/joycreator/avatar/file/Js.java app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java"
for f in SubParts PadDiamonds; do [ -f "app/src/main/java/cc/joycreator/avatar/ui/$f.java" ] && SRC="$SRC app/src/main/java/cc/joycreator/avatar/ui/$f.java"; done
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC tools/jvm-harness/CardOrderTest.java || exit 1
java -cp "$OUT" CardOrderTest
