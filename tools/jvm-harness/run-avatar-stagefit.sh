#!/usr/bin/env bash
# StageFitTest: the character is framed like the pilot's (audit item 6). Pure Java; no Gradle.
# Usage:  bash tools/jvm-harness/run-avatar-stagefit.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-stagefit
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/avatar/ui/StageFit.java tools/jvm-harness/StageFitTest.java || exit 1
java -cp "$OUT" StageFitTest
