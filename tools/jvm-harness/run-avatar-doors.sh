#!/usr/bin/env bash
# RoomDoorTest: every door opens the new Avatar Studio room with the character it asked for; classic characters open
# there too (cloud job 23). Pure Java plus the PC stand-in for org.json; no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-doors
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/RoomDoor.java \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/FormatCheck.java \
  app/src/main/java/cc/joycreator/avatar/file/LooseCharacter.java \
  app/src/main/java/cc/joycreator/avatar/file/Stances.java \
  app/src/main/java/cc/joycreator/avatar/file/ClassicCharacter.java \
  tools/jvm-harness/RoomDoorTest.java || exit 1
java -cp "$OUT" RoomDoorTest
