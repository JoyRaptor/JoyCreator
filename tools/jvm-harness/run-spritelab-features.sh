#!/usr/bin/env bash
# SpriteLabFeatureJudgeTest: the P058 onion / P060 swipe / P061 undo device checks' verdicts (app/src/debug
# FeatureBenchJudge). Pure Java. Must pass as built, and must FAIL with the judge's loose rules planted.
# Usage:  bash tools/jvm-harness/run-spritelab-features.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-spritelab-features
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/debug/java/com/fadcam/ui/faditor/sprite/FeatureBenchJudge.java \
  tools/jvm-harness/SpriteLabFeatureJudgeTest.java || exit 1
rc=0
java -cp "$OUT" SpriteLabFeatureJudgeTest || rc=1
echo "--- with the loose rules planted (must fail) ---"
if java -cp "$OUT" SpriteLabFeatureJudgeTest fault; then
  echo "FAIL the planted wrong rules went unseen"; rc=1
else
  echo "PASS the planted wrong rules are seen"
fi
exit $rc
