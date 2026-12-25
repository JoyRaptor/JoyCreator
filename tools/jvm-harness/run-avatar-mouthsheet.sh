#!/usr/bin/env bash
# MouthSheetTest: a sheet of mouths cut, sorted by sound and put on a character at every head angle (P113). Pure Java, no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-mouthsheet.sh [an own sheet.png, across, down]...   (pictures of the result: tools/jvm-harness/out-avatar-mouthsheet)
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-mouthsheet
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/solve/Pics.java \
  app/src/main/java/cc/joycreator/avatar/file/{Js,CharacterFile,FormatCheck,PartOps,StarterOps,Marks,AngleOps,BodyAngles,MouthFit}.java \
  app/src/main/java/cc/joycreator/avatar/intake/{SheetCutter,MouthSort}.java \
  tools/jvm-harness/MouthSheetTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" MouthSheetTest "$@"
