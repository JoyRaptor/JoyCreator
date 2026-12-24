#!/usr/bin/env bash
# LooseEndsTest: a character worked on impatiently: parts others hang on removed, drawings swapped, Undo through all of it. Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-looseends.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-looseends
rm -rf tools/jvm-harness/out-avatar-looseends; mkdir -p "$OUT"
F=app/src/main/java/cc/joycreator/avatar

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/android/util/Log.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $F/file/Js.java $F/file/CharacterFile.java $F/file/CharacterDoc.java $F/file/CharacterOpen.java $F/file/FormatCheck.java \
  $F/file/PartOps.java $F/file/LimbOps.java $F/file/AngleOps.java $F/file/BodyAngles.java $F/file/Stances.java $F/file/Tone.java $F/file/PinName.java $F/file/Marks.java $F/file/StarterOps.java \
  $F/ui/RoomEdit.java \
  tools/jvm-harness/LooseEndsTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" LooseEndsTest
