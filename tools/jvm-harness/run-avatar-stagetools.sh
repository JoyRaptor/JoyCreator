#!/usr/bin/env bash
# StageToolsTest: which round buttons the stage column shows per stage (AVA-p). Pure Java.
# Usage:  bash tools/jvm-harness/run-avatar-stagetools.sh [a StageTools.java to compile instead, e.g. one with a planted fault]
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-avatar-stagetools
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=${1:-app/src/main/java/cc/joycreator/avatar/ui/StageTools.java}
javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC" tools/jvm-harness/StageToolsTest.java || exit 1
java -cp "$OUT" StageToolsTest
