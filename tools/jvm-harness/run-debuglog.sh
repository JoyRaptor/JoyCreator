#!/usr/bin/env bash
# DebugLogTest: FR1-bits, the debug log holds nothing private, keeps its size, and is searched where its words are shown.
#   bash tools/jvm-harness/run-debuglog.sh
set -u
cd "$(dirname "$0")/../.." || exit 1

OUT=tools/jvm-harness/out-debuglog
rm -rf "$OUT"; mkdir -p "$OUT"

L=app/src/main/java/cc/joycreator/log
javac -nowarn -encoding UTF-8 -d "$OUT" \
  $L/Scrub.java $L/LogLine.java $L/LogRows.java $L/OldLog.java \
  tools/jvm-harness/DebugLogTest.java || exit 1

# only told, never a failure: a log line that is new or changed loses its words until the list is made again
PY=$(command -v python3 || command -v python)
[ -n "$PY" ] && { PYTHONUTF8=1 "$PY" -B tools/make_log_lines.py --missing || true; }

java -Dfile.encoding=UTF-8 -cp "$OUT" cc.joycreator.log.DebugLogTest || exit 1

if [ -n "$PY" ]; then PYTHONUTF8=1 "$PY" -B tools/jvm-harness/test_log_lines.py || exit 1; else echo "NOT RUN: the log line list: no python on this machine"; fi

# a log an older version left on the phone: the real LogBook and LogFile on a stand-in for the phone's downloads
rm -rf "$OUT/old"; mkdir -p "$OUT/old"
SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
javac -nowarn -encoding UTF-8 -d "$OUT/old" -sourcepath "tools/jvm-harness/oldlog-stubs${SEP}app/src/main/java" \
  tools/jvm-harness/OldLogFileTest.java || exit 1
java -Dfile.encoding=UTF-8 -cp "$OUT/old" cc.joycreator.log.OldLogFileTest
