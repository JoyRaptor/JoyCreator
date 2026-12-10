#!/usr/bin/env bash
# JoyBrushDoorTest: W1-P026, a JoyBrush puppet stage (art.png + puppet.json) becomes a pinned character, its extra
# boards (mouth shapes, expression buttons) its other looks. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-joybrushdoor.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-joybrushdoor
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/android/util/Log.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java \
  app/src/main/java/cc/joycreator/avatar/file/FormatCheck.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterOpen.java \
  app/src/main/java/cc/joycreator/avatar/intake/WholeDrawing.java \
  app/src/main/java/cc/joycreator/avatar/solve/J.java \
  app/src/main/java/cc/joycreator/avatar/solve/Signals.java \
  app/src/main/java/cc/joycreator/avatar/ui/SignalMap.java \
  app/src/main/java/cc/joycreator/avatar/intake/BoardDrawings.java \
  app/src/main/java/cc/joycreator/avatar/intake/JoyBrushDoor.java \
  tools/jvm-harness/JoyBrushDoorTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" JoyBrushDoorTest
