#!/usr/bin/env bash
# ClassicMouthTest: a classic character's talking mouth still talks in the new Avatar room (viseme cells become the
# room's mouth shapes; a VoiceMouth take moves it). Pure Java plus the PC stand-in for org.json; no Gradle.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-classic-mouth
rm -rf "$OUT"; mkdir -p "$OUT"
F=app/src/main/java/cc/joycreator/avatar/file
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $(find app/src/main/java/cc/joycreator/avatar/solve -name '*.java' ! -name 'BitmapPics.java') \
  app/src/main/java/cc/joycreator/avatar/studio/VoiceMouth.java \
  $F/Js.java $F/CharacterFile.java $F/FormatCheck.java $F/LooseCharacter.java $F/Stances.java $F/ClassicCharacter.java \
  tools/jvm-harness/ClassicMouthTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" ClassicMouthTest
