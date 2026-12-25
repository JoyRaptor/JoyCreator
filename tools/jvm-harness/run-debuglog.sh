#!/usr/bin/env bash
# DebugLogTest: FR1-bits, the debug log holds nothing private, keeps its size, and is searched where its words are shown.
#   bash tools/jvm-harness/run-debuglog.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-debuglog
rm -rf "$OUT"; mkdir -p "$OUT"

L=app/src/main/java/cc/joycreator/log
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $L/Scrub.java $L/ScrubTags.java $L/LogLine.java $L/LogRows.java $L/OldLog.java \
  tools/jvm-harness/DebugLogTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT" cc.joycreator.log.DebugLogTest