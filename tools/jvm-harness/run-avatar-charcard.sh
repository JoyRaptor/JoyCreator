#!/usr/bin/env bash
# CharacterCardTest: the whole character's Set up card and body pins as the pilot's (parity item 21).
# Usage:  bash tools/jvm-harness/run-avatar-charcard.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-charcard
rm -rf "$OUT"; mkdir -p "$OUT"
SRC="studiokit/src/main/java/com/fadcam/ui/faditor/Studio.java tools/jvm-harness/stubs/android/util/Log.java $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java')
  app/src/main/java/cc/joycreator/avatar/file/Js.java app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java
  app/src/main/java/cc/joycreator/avatar/file/CharacterDoc.java"
for f in BodyPins; do [ -f "app/src/main/java/cc/joycreator/avatar/ui/$f.java" ] && SRC="$SRC app/src/main/java/cc/joycreator/avatar/ui/$f.java"; done
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC tools/jvm-harness/CharacterCardTest.java || exit 1
java -cp "$OUT" CharacterCardTest
