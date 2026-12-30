#!/usr/bin/env bash
# The person's AI key is never kept unlocked: saved, left over by an earlier build, or stopped half way. The REAL AiKeyRules,
# with a lock that fails.
# Usage:  bash tools/jvm-harness/run-aikey.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-aikey.$$
trap 'case "$OUT" in tools/jvm-harness/out-*) rm -rf "$OUT";; esac' EXIT
mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/com/fadcam/ui/faditor/ai/AiKeyRules.java \
  tools/jvm-harness/aikey/AiKeyRulesTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.faditor.ai.AiKeyRulesTest
