#!/usr/bin/env bash
# Saving films and pictures into Downloads: nothing lost, nothing half (cc/joycreator/files/SaveRun).
# Usage: bash tools/jvm-harness/run-saverun.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-saverun
rm -rf tools/jvm-harness/out-saverun; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/files/SaveRun.java tools/jvm-harness/SaveRunTest.java || exit 1
java -cp "$OUT" cc.joycreator.files.SaveRunTest
