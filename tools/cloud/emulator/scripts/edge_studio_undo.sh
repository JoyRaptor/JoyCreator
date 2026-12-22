# Studio edge hunt: 12 duplicates, Undo 50 times, Redo 50 times; a second export while one runs; rotate in a drag.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media; vid long 1280x720 90
THREE='{"clips":[c("wide",3000,0),c("tall",3000,1),c("strip",3000,2)]}'
count() { project_json "$1" | python3 -c "import sys,json; print(len(json.load(sys.stdin)['timeline']['clips']))"; }
saved() { key 3; settle 3; count "$1"; adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio -e project_id "$1" >/dev/null; settle 8; }

echo "######## undo and redo"
proj TEST-undo "$THREE"; adb logcat -c; C0=0; open_studio TEST-undo
for s in 1 2 3 4 5 6; do has "=Duplicate" && break; adb shell input swipe 800 2105 450 2105 800; settle 2; done; see undo_bar
has "=Duplicate" || say "walk: never found Duplicate"
for i in $(seq 1 12); do tap_text "=Duplicate"; settle 2; done
see undo_before; echo "clips after 12 duplicates: $(saved TEST-undo)"
see undo_reopened
read ux uy <<<"$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml btn_undo)"; read rx ry <<<"$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml btn_redo)"
echo "undo at $ux,$uy redo at $rx,$ry"
adb shell "i=0; while [ \$i -lt 50 ]; do input tap $ux $uy; i=\$((i+1)); done"; settle 5; see undo_after50; calm "50 undos"
echo "clips after 50 undos: $(saved TEST-undo)"
adb shell "i=0; while [ \$i -lt 50 ]; do input tap $rx $ry; i=\$((i+1)); done"; settle 5; see redo_after50; calm "50 redos"
echo "clips after 50 redos: $(saved TEST-undo)"

echo "######## a second export while one runs"
proj TEST-two '{"clips":[c("long",90000,0)]}'; adb logcat -c; C0=0; open_studio TEST-two
exps() { adb shell 'find /sdcard/Documents/JoyCreatorTest -name "*.mp4" -exec stat -c "%s %n" {} \;' | grep TEST; }
go() { tap_text btn_export >/dev/null 2>&1 || tap 953 47; settle 3; see "$1_sheet"; tap_text "Export Now" >/dev/null 2>&1; settle 4; see "$1_after"; }
go first; has "=Export Now" && { echo "first tap did not start it; tapping again"; tap_text "=Export Now"; settle 5; }; see first_running; key 4; settle 4; go second; calm "a second export while one runs"; echo "exports:"; exps
tap_text "=Cancel" >/dev/null 2>&1; settle 3; see two_cancelled

echo "######## rotate in the middle of a drag"
proj TEST-turn "$THREE"; adb logcat -c; C0=0; open_studio TEST-turn
adb shell "input motionevent DOWN 750 1650; sleep 1; input motionevent MOVE 500 1650"
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 6; see turned_drag
adb shell input motionevent UP 400 800; settle 2; calm "rotating mid-drag"
adb shell settings put system user_rotation 0; settle 6; see turned_back; calm "rotating back"
echo "clips after the turn: $(saved TEST-turn)"
