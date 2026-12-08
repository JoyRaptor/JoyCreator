# SAFE-1 owed item 0: Library, a project that has a kept copy: "Bring back an earlier copy", pick it, confirm, open it
# in Studio. The kept copy is made by hand from the demo project with a different name. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-30}; }

through_intro
settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')
adb shell am force-stop "$PKG"; settle 2
P="files/faditor/projects/$PID"
adb shell "run-as $PKG cat $P/project.json" > /tmp/p.json
sed 's/Joy Creator demo/Earlier demo/g' /tmp/p.json > /tmp/old.json
adb push /tmp/old.json /data/local/tmp/old.json >/dev/null; adb shell chmod 644 /data/local/tmp/old.json
adb shell "run-as $PKG mkdir -p $P/backups"
adb shell "run-as $PKG cp /data/local/tmp/old.json $P/backups/replaced-20261208-101500-000.json" && echo "kept copy placed"

adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay library >/dev/null; settle 12
shot library; hold_text "Joy Creator demo" || echo "NO demo card"; settle 4; shot item_sheet; list item_sheet 20
tap_text "Bring back an earlier copy" || { swipe 540 1800 540 900 400; settle 2; tap_text "Bring back an earlier copy"; }
settle 4; shot copies; list copies 20
tap_text "Replaced by another save"; settle 4; shot confirm; list confirm 20
tap_text "=Bring it back"; settle 6; shot done; list done 20
echo "== name in project.json now:"; adb shell "run-as $PKG cat $P/project.json" | grep -o '"name": *"[^"]*"' | head -3
echo "== kept:"; adb shell "run-as $PKG ls $P/backups"
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 20
shot opened_in_studio
adb logcat -d -s AndroidRuntime:E | tail -30
echo "script done"
