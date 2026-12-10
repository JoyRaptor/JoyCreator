#!/usr/bin/env bash
# LookBenchJudgeTest: the VL-d device check's verdict (app/src/debug LookBenchJudge). Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-look-bench-judge
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/debug/java/com/fadcam/vislab/studio/LookBenchJudge.java \
  tools/jvm-harness/LookBenchJudgeTest.java || exit 1
java -cp "$OUT" LookBenchJudgeTest
