# Bookmarks menu walk: seeds coloured bookmarks and one region into the demo project, opens the marks list from the
# floating chip, and takes pictures upright and sideways. Used for BEFORE and AFTER. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
editor() { adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 20; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }
open_marks() { tap_text "Open the marks list" >/dev/null 2>&1 || { shot no_marks_chip; dump no_marks_chip; res "FAIL no marks chip"; }; settle 4; }

through_intro; settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')
echo "project: $PID"; [ -n "$PID" ] || { res "FAIL no demo project"; exit 1; }
adb shell am force-stop "$PKG"; settle 2

cat > /tmp/marks.json <<'J'
{"schemaVersion":1,"points":[
{"id":"a","name":"Start","timeMs":0,"color":1},
{"id":"b","name":"Good take","timeMs":2000,"color":0},
{"id":"c","name":"Cut here","timeMs":2300,"color":2},
{"id":"d","name":"Music in","timeMs":2600,"color":3},
{"id":"e","name":"The long one with a very long name to clip","timeMs":6000,"color":1}],
"regions":[{"id":"r","name":"Intro","inMs":1000,"outMs":4000,"color":3,"exportEnabled":true}],
"activeRegionId":null,"loopEnabled":false}
J
adb push /tmp/marks.json /data/local/tmp/marks.json >/dev/null
adb shell "run-as $PKG cp /data/local/tmp/marks.json files/faditor/projects/$PID/timeline-marks.json"

editor; shot studio_upright
open_marks; shot menu_upright; dump menu_upright
tap_text "Regions" >/dev/null 2>&1; settle 3; shot regions_upright; dump regions_upright
key 4; settle 3; shot after_back; dump after_back

# --- the new drawer's jobs (skipped on a build that still has the old popup) ---
marks() { adb shell "run-as $PKG cat files/faditor/projects/$PID/timeline-marks.json" 2>/dev/null | tr -d '\r'; }
count() { marks | python3 -c 'import json,sys; print(len(json.load(sys.stdin)["points"]))'; }
clock() { dump >/dev/null; python3 - <<'PY'
import xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    if n.get('resource-id','').endswith('/time_current'): print(n.get('text')); break
PY
}
open_marks; shot reopened; dump reopened
dump >/dev/null   # (dump's own status is not the answer)
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Drop a bookmark" | grep -qv '^0$'; then
    tap_text "Bookmarks" >/dev/null 2>&1; settle 2
    N=$(count)
    tap_text "Move to the playhead" >/dev/null 2>&1; settle 2
    key 4; settle 2
    tap_text "btn_play" >/dev/null 2>&1 || tap_text "Play" >/dev/null 2>&1; settle 1
    open_marks; A=$(clock); tap_text "colour 3 of 4" >/dev/null 2>&1; settle 2; B=$(clock); settle 2; C=$(clock)
    echo "clock while dropping: $A $B $C"
    [ "$(count)" = $((N + 1)) ] && res "PASS one tap on a colour drops a bookmark" || res "FAIL drop: $(count) bookmarks, had $N"
    [ "$B" != "$C" ] && res "PASS the film kept playing ($B then $C)" || res "FAIL playback stopped at $B"
    shot dropped_while_playing
    tap_text "btn_play" >/dev/null 2>&1 || tap_text "Pause" >/dev/null 2>&1; settle 2
    M=$(count); tap_text "Delete bookmark" >/dev/null 2>&1; settle 2; shot deleted
    [ "$(count)" = $((M - 1)) ] && res "PASS one tap deletes" || res "FAIL delete: $(count), had $M"
    key 4; settle 3
    tap_text "btn_undo" >/dev/null 2>&1 || tap_text "Undo" >/dev/null 2>&1; settle 3
    [ "$(count)" = "$M" ] && res "PASS one Undo brings it back" || res "FAIL undo: $(count), wanted $M"
    shot after_undo_dots
    open_marks; tap_text "Change its colour" >/dev/null 2>&1; settle 2; shot colour_strip
    tap_text "Mark colour 4 of 4" >/dev/null 2>&1; settle 2; shot recoloured
    tap_text "The long one" >/dev/null 2>&1; settle 3; L=$(clock); echo "jumped to $L"; shot jumped
    key 4; settle 3
    # tap the mini-map near the dot at 6.0s: the playhead must land exactly there
    dump >/dev/null
    XY=$(python3 - "$(adb shell wm density | tr -d '\r' | awk '{print $NF}')" <<'PY'
import re, sys, xml.etree.ElementTree as ET
d = int(sys.argv[1]) / 160
tl = tot = None
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    rid = n.get('resource-id','')
    if rid.endswith('/editor_timeline'): tl = list(map(int, re.findall(r'\d+', n.get('bounds'))))
    if rid.endswith('/time_total'): tot = n.get('text')
if tl and tot:
    p = [float(x) for x in re.findall(r'[\d.]+', tot)]
    total = p[-1] + (60 * p[-2] if len(p) > 1 else 0)
    x0, y0, x1, y1 = tl
    if total > 6: print(int(x0 + 8*d + 6.0/total * (x1 - x0 - 16*d) + 5*d), int(y0 + 4*d))
PY
)
    if [ -n "$XY" ]; then
        tap_text "The long one" >/dev/null 2>&1
        adb shell input swipe 60 $(echo $XY | cut -d' ' -f2) 60 $(echo $XY | cut -d' ' -f2) 60; settle 2
        adb shell input tap $XY; settle 3; T=$(clock); shot dot_tapped
        [ "$T" = "$L" ] && res "PASS a tap beside the dot lands on the bookmark ($T)" || res "FAIL dot tap: at $T, bookmark is $L"
    else res "NOTE film too short or no timeline bounds for the dot tap"; fi
    open_marks
else res "NOTE old menu or wrong tab: no new jobs run"; fi
key 4; settle 3
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_sideways
open_marks; shot menu_sideways; dump menu_sideways
key 4; settle 2
adb shell settings put system user_rotation 0; settle 3
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
