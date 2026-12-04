#!/usr/bin/env bash
# StanceKindsTest: stance pictures and the "A new stance" sheet (kinds, unique names). Pure Java, no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-stancekinds.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-stancekinds
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/solve/Pics.java \
  app/src/main/java/cc/joycreator/avatar/file/Js.java \
  app/src/main/java/cc/joycreator/avatar/file/CharacterFile.java \
  app/src/main/java/cc/joycreator/avatar/file/Stances.java \
  app/src/main/java/cc/joycreator/avatar/file/StanceIcon.java \
  tools/jvm-harness/StanceKindsTest.java || exit 1
java -Djava.awt.headless=true -cp "$OUT" StanceKindsTest
