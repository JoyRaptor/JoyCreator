#!/usr/bin/env bash
# StageAidsTest: Hold this pose (frozen copy of the signals) and Onion skin (which set to ghost). Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-stageaids.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-stageaids
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/solve/J.java \
  app/src/main/java/cc/joycreator/avatar/solve/Signals.java \
  app/src/main/java/cc/joycreator/avatar/ui/StageAids.java \
  tools/jvm-harness/StageAidsTest.java || exit 1
java -cp "$OUT" StageAidsTest
