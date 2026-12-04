#!/usr/bin/env bash
# ExportFailureReportTest — the copyable export-failure report, off device. Pure Java.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-exportfailreport
rm -rf "$OUT"; mkdir -p "$OUT"
D=app/src/main/java/com/fadcam/ui/faditor/export
javac -nowarn -encoding UTF-8 -d "$OUT" \
  tools/jvm-harness/stubs/androidx/annotation/NonNull.java \
  tools/jvm-harness/stubs/androidx/annotation/Nullable.java \
  $D/ExportFailureCause.java $( [ -f $D/ExportFailureReport.java ] && echo $D/ExportFailureReport.java ) \
  tools/jvm-harness/ExportFailureReportTest.java || exit 1
java -cp "$OUT" ExportFailureReportTest
rc=$?; rm -rf "$OUT"; exit $rc
