#!/usr/bin/env bash
# The sound drawer's rows re-read each other after a fade.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-rowrefresh
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/faditor/tools
javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC/RowRefreshers.java" tools/jvm-harness/RowRefreshersTest.java || exit 1
java -cp "$OUT" RowRefreshersTest || exit 1
n=$(grep -c "rows::all));" "$SRC/AudioDrawerTabs.java")
[ "$n" -ge 2 ] || { echo "FAIL: the fade rows do not re-read the whole tab"; exit 1; }
echo "ok   both fade rows re-read the whole tab"
