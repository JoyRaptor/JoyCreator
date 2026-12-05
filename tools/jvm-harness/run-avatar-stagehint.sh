#!/usr/bin/env bash
# StageHintTest: the stage's hint and close-in follow the part in hand (audit item 7). Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-stagehint.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-stagehint
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/StageHint.java tools/jvm-harness/StageHintTest.java || exit 1
java -cp "$OUT" StageHintTest
