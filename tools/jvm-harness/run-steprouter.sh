#!/usr/bin/env bash
# StepRouterTest: Joybot per-step model routing (BOT-4), off device. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-steprouter
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/StepRouter.java \
  tools/jvm-harness/StepRouterTest.java || exit 1
[ -f "$OUT/StepRouterTest.class" ] || { echo "compile did not run"; exit 1; }
java -cp "$OUT" StepRouterTest
