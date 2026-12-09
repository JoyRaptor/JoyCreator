#!/usr/bin/env bash
# RevisionGuardTest: Joybot stops before changing a project that moved under it (BOT-3), off device.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-revisionguard
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $(find tools/jvm-harness/joybot-bench/shim/org/json -name '*.java') \
  app/src/main/java/com/fadcam/ui/faditor/ai/joybot/RevisionGuard.java \
  tools/jvm-harness/RevisionGuardTest.java || exit 1
[ -f "$OUT/RevisionGuardTest.class" ] || { echo "compile did not run"; exit 1; }
java -cp "$OUT" RevisionGuardTest
