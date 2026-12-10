#!/usr/bin/env bash
# MouthSheetTest (P113): a 4x4 sheet of mouths sorted from the pixels (MouthSort), cut by the room's cutter, put on Pip at every head
# angle (MouthSheet), then drawn by the room's own solver at every angle and for the voice's shapes. Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-mouthsheet.sh [--write-sheet <png>]
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-mouthsheet
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/Marks.java \
  app/src/main/java/cc/joycreator/avatar/file/AngleOps.java \
  app/src/main/java/cc/joycreator/avatar/file/MouthSheet.java \
  app/src/main/java/cc/joycreator/avatar/intake/SheetCutter.java \
  app/src/main/java/cc/joycreator/avatar/intake/MouthSort.java \
  $(find app/src/main/java/cc/joycreator/avatar/solve -name '*.java' ! -name 'BitmapPics.java') \
  tools/jvm-harness/MouthSheetTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" MouthSheetTest "$@"
