#!/usr/bin/env bash
# The sound drawer's rows re-read each other after a fade.
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-rowrefresh
rm -rf "$OUT"; mkdir -p "$OUT"
SRC=app/src/main/java/com/fadcam/ui/faditor/tools
javac -nowarn -encoding UTF-8 -d "$OUT" "$SRC/RowRefreshers.java" tools/jvm-harness/RowRefreshersTest.java || exit 1
java -cp "$OUT" RowRefreshersTest || exit 1
# Both fade rows are built in fadeLine, which hands each the re-read it was given; its two callers (the drawer's Sound tab
# and the Volume panel) must each give it the one that reads every row again.
TABS="$SRC/AudioDrawerTabs.java"
n=$(grep -c "rows.add(fadeRow(.*, everyRow));" "$TABS")
all=$(grep -c "fadeRow(ctx" "$TABS")
[ "$n" -eq 2 ] && [ "$all" -eq 2 ] || { echo "FAIL: the fade rows do not re-read the whole tab"; exit 1; }
tab=$(grep -A1 "root.addView(fadeLine(" "$TABS" | grep -c "rows, rows::all));")
panel=$(grep "View line = fadeLine(" "$TABS" | grep -c "rows, () -> { rows.all(); after.run(); });")
[ "$tab" -eq 1 ] && [ "$panel" -eq 1 ] || { echo "FAIL: a caller of the fade rows does not re-read them all"; exit 1; }
echo "ok   both fade rows re-read the whole tab"
