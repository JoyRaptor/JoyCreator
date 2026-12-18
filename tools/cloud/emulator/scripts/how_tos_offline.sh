# BOT2-g (12-11): with NO AI connected (a fresh emulator has none), Joybot's chat in each room still offers ideas that
# work: a "How do I…" the help book answers on the phone. For the Library, VisLab and TextLab: open the room through the
# debug door, open Joybot's chat from the room's own Joybot button, check the how-to button is offered, tap it and check
# the help book's answer appears (not "needs an AI"). Checks are printed PASS/FAIL; a summary line ends the log.
. "$HERE_LIB/lib_app.sh"
PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1"; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
choose_folder || echo "choose_folder stopped early"
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true

# room <door> <joybot button words> <how-to button> <words of its answer>
room() {
    local door="$1" button="$2" howto="$3" answer="$4"
    adb shell am force-stop "$PKG"; settle 3
    adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room "$door" >/dev/null
    settle 12
    shot "${door}_room"
    if ! tap_text "$button" >/dev/null; then bad "$door: no Joybot button ('$button')"; return; fi
    if ! wait_for "$howto" 25 >/dev/null; then
        shot "${door}_chat"; dump "${door}_chat"
        bad "$door: the chat offers no '$howto' (the room's ideas: ui_${door}_chat.xml)"
        key 4; return
    fi
    ok "$door: with no AI the chat offers '$howto'"
    shot "${door}_chat"
    tap_text "$howto" >/dev/null; settle 4
    if wait_for "$answer" 15 >/dev/null; then ok "$door: tapping it answers from the help book ('$answer')"
    else bad "$door: no help-book answer after the tap"; fi
    dump "${door}_answer"
    if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "needs an AI" | grep -qx 0; then ok "$door: no 'needs an AI'"
    else bad "$door: it said the idea needs an AI"; fi
    shot "${door}_answer"
    key 4; settle 2
}
room library-new "Joybot: find" "How do I search my library?" "filter by kind"
room vislab "=Joybot" "How do I build a look from scratch?" "In MusicScape tap Edit"
room textlab "Joybot, your helper" "How do I save my look?" "Save keeps your look"
echo "HOW_TOS_OFFLINE: $PASS passed, $FAIL failed"
