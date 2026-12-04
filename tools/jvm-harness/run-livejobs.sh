#!/usr/bin/env bash
# LiveJobsTest: the live strip's job registry. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-livejobs
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  app/src/main/java/com/fadcam/ui/livestrip/LiveJobs.java \
  tools/jvm-harness/LiveJobsTest.java || exit 1
java -cp "$OUT" LiveJobsTest
