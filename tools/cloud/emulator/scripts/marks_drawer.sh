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
key 4; settle 3
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 8
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot studio_sideways
open_marks; shot menu_sideways; dump menu_sideways
key 4; settle 2
adb shell settings put system user_rotation 0; settle 3
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
