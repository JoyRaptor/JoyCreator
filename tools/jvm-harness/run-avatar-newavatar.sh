#!/usr/bin/env bash
# NewAvatarTest: the menu's Create new avatar (blank page) and Add pictures (into the open character). Pure Java, no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-newavatar.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-newavatar
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/solve/Pics.java \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/FormatCheck.java \
  app/src/main/java/cc/joycreator/avatar/file/LooseCharacter.java \
  app/src/main/java/cc/joycreator/avatar/file/NewAvatar.java \
  tools/jvm-harness/NewAvatarTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" NewAvatarTest
