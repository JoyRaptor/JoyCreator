# 12-11: the debug room door's "lobby" must land on the lobby even when another screen was last on top of the app's task
# (Note 9 queue run 328: after the Story Board, force-stop + door lobby brought the Story Board back; Detect never seen).
. "$HERE_LIB/lib_app.sh"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1"; }
through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
adb shell am start -W -n "$DOOR" -e room storyboard >/dev/null; settle 8
shot storyboard
dump storyboard
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Story Board" | grep -qv '^0$' && ok "the door opened the Story Board" || bad "the Story Board did not open"
# as the queue script does: Home, force-stop, door lobby
key KEYCODE_HOME; adb shell am force-stop "$PKG"; settle 3
adb shell am start -W -n "$DOOR" -e room lobby >/dev/null; settle 10
shot lobby_after_door
dump lobby
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Story Board" | grep -qx '0' && ok "the Story Board is gone" || bad "the Story Board is still on top"
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Detect" | grep -qv '^0$' && ok "Detect is on the lobby's floor" || bad "no Detect on screen"
# the same with the app still running (no force-stop): the door must still clear the Story Board off the lobby
adb shell am start -W -n "$DOOR" -e room storyboard >/dev/null; settle 8
dump storyboard2
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Story Board" | grep -qv '^0$' && ok "the door opened the Story Board again" || bad "the Story Board did not open again"
key KEYCODE_HOME; settle 2
adb shell am start -W -n "$DOOR" -e room lobby >/dev/null; settle 8
shot lobby_after_door_live
dump lobby2
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Story Board" | grep -qx '0' && ok "app running: the Story Board is gone" || bad "app running: the Story Board is still on top"
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Detect" | grep -qv '^0$' && ok "app running: Detect is on the lobby's floor" || bad "app running: no Detect on screen"
echo "door_lobby: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
