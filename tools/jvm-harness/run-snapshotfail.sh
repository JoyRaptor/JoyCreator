#!/usr/bin/env bash
# SnapshotFailureTest: STU-8j, "could not read your project" names its case, can be retried, keeps the file.
#   bash tools/jvm-harness/run-snapshotfail.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-snapshotfail
rm -rf "$OUT"; mkdir -p "$OUT"
D=app/src/main/java/com/fadcam/ui/faditor/export

javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $D/ExportFailureCause.java $D/ExportFailureReport.java $D/SnapshotFailurePolicy.java \
  tools/jvm-harness/SnapshotFailureTest.java || exit 1
[ -f "$OUT/SnapshotFailureTest.class" ] || { echo "no SnapshotFailureTest class - the compile did not run"; exit 1; }
java -cp "$OUT" SnapshotFailureTest
rc=$?; rm -rf "$OUT"; exit $rc
