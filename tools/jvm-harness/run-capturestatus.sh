#!/usr/bin/env bash
# CaptureStatusTest -- BOT4-a: "is Capture running / is it recording" answered locally, no model.
# Pure Java: CaptureRules + the androidx annotation stubs.
# Positive control: CAPTURESTATUS_BASE=<git rev> compiles against that revision's CaptureRules (a revision
# before the rule must FAIL to compile).
#
# Usage:  bash tools/jvm-harness/run-capturestatus.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-capturestatus
rm -rf "$OUT"; mkdir -p "$OUT"

RULES=app/src/main/java/com/fadcam/ui/faditor/ai/joybot/CaptureRules.java
if [ -n "${CAPTURESTATUS_BASE:-}" ]; then
  RULES="$OUT/CaptureRules.java"
  git show "$CAPTURESTATUS_BASE:app/src/main/java/com/fadcam/ui/faditor/ai/joybot/CaptureRules.java" > "$RULES" || exit 1
  echo "(positive control: CaptureRules from $CAPTURESTATUS_BASE)"
fi

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  "$RULES" tools/jvm-harness/CaptureStatusTest.java || exit 1
[ -f "$OUT/CaptureStatusTest.class" ] || { echo "no CaptureStatusTest class: the compile did not run"; exit 1; }

java -cp "$OUT" CaptureStatusTest
