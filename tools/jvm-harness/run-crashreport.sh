#!/usr/bin/env bash
# CrashReportTest: CRASH-1, the opt-in crash report holds the error, version, phone and Android, and nothing personal.
#   bash tools/jvm-harness/run-crashreport.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-crashreport
rm -rf "$OUT"; mkdir -p "$OUT"

javac -nowarn -encoding UTF-8 -d "$OUT" \
  app/src/main/java/cc/joycreator/crash/CrashReport.java \
  tools/jvm-harness/CrashReportTest.java || exit 1
[ -f "$OUT/CrashReportTest.class" ] || { echo "no CrashReportTest class - the compile did not run"; exit 1; }
java -cp "$OUT" CrashReportTest
