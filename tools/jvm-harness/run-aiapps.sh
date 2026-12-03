#!/usr/bin/env bash
# AiAppsTest: Joybot's AI-app launch buttons and "notices" (B-2, B-4), off device. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-aiapps
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/AiApps.java \
  tools/jvm-harness/AiAppsTest.java || exit 1
java -cp "$OUT" AiAppsTest
