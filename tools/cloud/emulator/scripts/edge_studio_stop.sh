# Studio edge hunt, interruptions: Undo and Redo many times; a kill, a phone call and Back in the middle of a drag, a trim and
# an export; two exports at once; a full phone during an export.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media; vid long 1280x720 90
THREE='{"clips":[c("wide",3000,0),c("tall",3000,1),c("strip",3000,2)],"textOverlays":[t(1,"HELLO",0.3)]}'
summ() { project_json "$1" | python3 -c "import sys,json
try:
    t=json.load(sys.stdin)['timeline']; print(len(t['clips']), [(c['inPointMs'],c['outPointMs']) for c in t['clips']][:8], len(t.get('textOverlays',[])))
except Exception as e: print('UNREADABLE', e)"; }
turns() { project_json "$1" | python3 -c "import sys,json; print([c.get('rotationDegrees') for c in json.load(sys.stdin)['timeline']['clips']])"; }
studio_back_out() { key 3; settle 3; }   # Home: the editor saves as it stops

echo "######## undo and redo"
proj TEST-undo "$THREE"; adb logcat -c; C0=0; open_studio TEST-undo
for i in $(seq 1 12); do tap_text "=Rotate" >/dev/null 2>&1; settle 1; done
studio_back_out; echo "after 12 rotates: $(turns TEST-undo)"; open_studio TEST-undo
for i in $(seq 1 12); do tap_text "=Rotate" >/dev/null 2>&1; settle 1; tap_text "=90°" >/dev/null 2>&1; settle 1; done
see undo_before
read ux uy <<<"$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml btn_undo)"; read rx ry <<<"$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml btn_redo)"
adb shell "i=0; while [ \$i -lt 50 ]; do input tap $ux $uy; i=\$((i+1)); done"; settle 4; see undo_after50; calm "50 undos"
adb shell "i=0; while [ \$i -lt 50 ]; do input tap $rx $ry; i=\$((i+1)); done"; settle 4; see redo_after50; calm "50 redos"
studio_back_out; echo "after 50 undo, 50 redo: $(turns TEST-undo)"

clipxy() { open_studio "$1"; see "$2_start"; }
echo "######## kill in the middle of a drag"
proj TEST-kill "$THREE"; adb logcat -c; C0=0; clipxy TEST-kill kill
B=$(summ TEST-kill)
adb shell "input motionevent DOWN 750 1650; sleep 1; input motionevent MOVE 500 1650; sleep 1; input motionevent MOVE 300 1650"; adb shell am force-stop $PKG; settle 2
echo "before drag kill: $B"; echo "after: $(summ TEST-kill)"; open_studio TEST-kill; see kill_reopen; calm "reopening after a kill mid-drag"
echo "######## a phone call in the middle of a drag"
adb shell "input motionevent DOWN 750 1650; sleep 1; input motionevent MOVE 500 1650"; adb emu gsm call 5550100; settle 5; shot call_drag
adb shell input motionevent UP 400 1650; adb emu gsm cancel 5550100; settle 5; see call_drag_after; calm "a call mid-drag"
in_studio || say "FAULT call mid-drag: not back in the editor (front: $(front))"
echo "######## Home and back in the middle of a drag"
adb shell "input motionevent DOWN 750 1650; sleep 1; input motionevent MOVE 500 1650"; key 3; settle 4
adb shell input motionevent UP 400 1650; adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" >/dev/null 2>&1; settle 6; see home_drag_after; calm "Home mid-drag"

echo "######## a kill, Back and a call in the middle of an export"
LONG='{"clips":[c("long",90000,0),c("big",2000,1)]}'
proj TEST-exp "$LONG"; adb logcat -c; C0=0; open_studio TEST-exp
exps() { adb shell "find /sdcard/Documents/JoyCreatorTest /sdcard/DCIM /sdcard/Movies /sdcard/Android/data/$PKG -name '*.mp4' 2>/dev/null | grep -v '/Clips/' | while read f; do stat -c '%s %n' \"\$f\"; done"; }
start_export() { tap_text btn_export >/dev/null 2>&1 || tap 953 47; settle 3; tap_text "Export Now" >/dev/null 2>&1; settle 2; }
start_export; see exp_running; echo "while running:"; exps
key 4; settle 3; see exp_back; calm "Back during an export"
key 4; settle 3; see exp_back2
open_studio_soft() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio -e project_id "$1" >/dev/null; settle 8; }
open_studio_soft TEST-exp; see exp_reentered; start_export; see exp_second; calm "a second export while one runs"
adb emu gsm call 5550100; settle 4; shot exp_call; adb emu gsm cancel 5550100; settle 4; see exp_call_after; calm "a call during an export"
echo "exports before kill:"; exps
adb shell am force-stop $PKG; settle 3; echo "exports after kill (a half file left behind?):"; exps
launch_app; settle 9; see exp_after_kill_lobby; open_studio TEST-exp; see exp_after_kill_studio; calm "reopening after a kill mid-export"

echo "######## a full phone during an export"
proj TEST-full '{"clips":[c("long",90000,0)]}'; adb logcat -c; C0=0; open_studio TEST-full
FREE=$(adb shell df /data | tail -1 | awk '{print $4}' | tr -d '\r'); echo "free kB: $FREE"
adb shell "fallocate -l $(( (FREE - 6000) * 1024 )) /data/local/tmp/TEST_fill" ; adb shell df /data | tail -1
start_export; for i in $(seq 1 20); do has "=Done" && break; settle 4; done; see full_export; calm "export on a full phone"
studio_back_out; echo "the project after: $(summ TEST-full)"
adb shell rm -f /data/local/tmp/TEST_fill; settle 2; open_studio TEST-full; see full_reopen; calm "after the full phone"
echo "exports:"; exps
