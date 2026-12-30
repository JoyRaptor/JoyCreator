#!/usr/bin/env bash
# CharacterShareTest: the shareable character file (P054): pack a character into one travelling file, open it again.
# Pure Java plus the PC stand-in for org.json; no Gradle.
#
# Usage:  bash tools/jvm-harness/run-avatar-share.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-share
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  studiokit/src/main/java/com/fadcam/joyfolder/ReadableNames.java \
  studiokit/src/main/java/com/fadcam/joyfolder/FileKind.java \
  studiokit/src/main/java/com/fadcam/joyfolder/WholeFile.java \
  app/src/main/java/cc/joycreator/avatar/perform/B64.java \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/FormatCheck.java \
  app/src/main/java/cc/joycreator/avatar/file/LooseCharacter.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterShare.java \
  tools/jvm-harness/CharacterShareTest.java || exit 1
java -cp "$OUT" CharacterShareTest
