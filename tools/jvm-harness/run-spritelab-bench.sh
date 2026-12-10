#!/usr/bin/env bash
# SpriteLabBenchJudgeTest: the W1-P063 device check's verdict (app/src/debug ReloadBenchJudge). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-spritelab-bench
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/debug/java/com/fadcam/ui/faditor/sprite/ReloadBenchJudge.java \
  tools/jvm-harness/SpriteLabBenchJudgeTest.java || exit 1
java -cp "$OUT" SpriteLabBenchJudgeTest
