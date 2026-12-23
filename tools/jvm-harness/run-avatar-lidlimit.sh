#!/usr/bin/env bash
# LidLimitTest: Happy's eyes at 0.55, and an upper and a lower lid together never close an eye by accident. Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-lidlimit.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-lidlimit
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  $(find app/src/main/java/cc/joycreator/avatar/solve -name '*.java' ! -name 'BitmapPics.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/ToppsUpgrade.java \
  app/src/main/java/cc/joycreator/avatar/perform/Moods.java \
  tools/jvm-harness/OldTopps.java \
  tools/jvm-harness/CharacterSolverTest.java \
  tools/jvm-harness/LidLimitTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" LidLimitTest
