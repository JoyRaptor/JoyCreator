#!/usr/bin/env bash
# BlinkCentreTest: Centre the blink (a blink drawing to one side of its eye is slid onto it). Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-blink.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-avatar-blink
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/cc/joycreator/avatar/solve/Pics.java \
  app/src/main/java/cc/joycreator/avatar/file/BlinkCentre.java \
  tools/jvm-harness/BlinkCentreTest.java || exit 1
java -cp "$OUT" BlinkCentreTest
