#!/usr/bin/env bash
# The usage reports an older version left on the phone are cleared once (cc.joycreator.quiet.StoredReports). Plain javac.
# Usage: bash tools/jvm-harness/run-oldreports.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-oldreports
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" app/src/main/java/cc/joycreator/quiet/StoredReports.java tools/jvm-harness/OldReportsTest.java || exit 1
java -cp "$OUT" cc.joycreator.quiet.OldReportsTest
