# Android's own Back in the rooms, on Android 13 (run on phone33). What a room opens inside itself closes first, or is asked
# about, and the room stays; with nothing open, Back leaves. With the predictive-Back flag on (12-22,
# enableOnBackInvokedCallback), Android never told the rooms: the first Back closed the whole room.
. "$HERE_LIB/lib_joybot.sh"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
through_intro; settle 3
see() {   # (a room busy drawing in software may not answer the first time)
    local i; for i in 1 2 3 4; do
        rm -f /tmp/v.xml; adb shell am broadcast -n "$PKG/com.fadcam.debug.ViewTreeDumpReceiver" --es out v.xml >/dev/null 2>&1
        adb exec-out run-as "$PKG" cat files/viewtree/v.xml > /tmp/ui.xml 2>/dev/null
        adb shell run-as "$PKG" rm -f files/viewtree/v.xml
        grep -q "<node" /tmp/ui.xml && break; settle 4
    done
    [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1")" != 0 ]
}
vtap() {   # (the app's own view dump: uiautomator never answers while a look moves)
    see "$1"
    python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" | while read -r x y; do y=$((y + ${2:-0})); adb shell input tap "$x" "$y"; echo "tap '$1' at $x,$y"; done
}
room() {   # room <door> <activity>
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room "$1" >/dev/null 2>&1; settle 16
    see "Send this crash report" && { vtap "Not now"; settle 4; }
    see "=Got it" && { vtap "=Got it"; settle 2; }
    in_front "$2" && return 0
    res "FAIL $1: the room did not open"; shot "$1-not-open"; return 1
}
back_then() {   # back_then <door> <activity> <seen while open> <what it is>: Back closes that, the next Back leaves
    see "$3" || { res "FAIL $1: $4 did not open"; shot "$1-not-shown"; return; }
    shot "$1-1-open"; key 4; settle 5; shot "$1-2-back"
    in_front "$2" || { res "FAIL $1: Back closed the room over $4"; return; }
    see "$3" && { res "FAIL $1: Back did not close $4"; return; }
    res "PASS $1: Back closes $4, the room stays"
    key 4; settle 5
    in_front "$2" && res "FAIL $1: the next Back leaves the room" || res "PASS $1: the next Back leaves the room"
}
room textlab TextLabActivity && {
    vtap "=Melt and round" 34; settle 5; shot textlab-1-changed
    key 4; settle 5; shot textlab-2-back
    in_front TextLabActivity && res "PASS textlab: Back with unsaved changes asks, the room stays" || res "FAIL textlab: Back closed the room over unsaved changes"
}
room vislab VisLabActivity && { vtap "=Edit"; settle 6; back_then vislab VisLabActivity "Add a layer" "the drawer"; }
echo "script done"
