#!/usr/bin/env bash
# JoybotReachTest (BOT4-f): the words Joybot's Avatar tools understand (character names, pose names on Topps, head turns). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-joybot-reach.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-joybot-reach
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/perform/JoybotReach.java \
  tools/jvm-harness/JoybotReachTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" JoybotReachTest
