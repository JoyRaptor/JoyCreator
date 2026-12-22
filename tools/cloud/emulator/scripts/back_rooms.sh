# Android's own Back in the rooms, on Android 13 (run on phone33): with Joybot's chat open beside the room, Back closes the
# chat and the room stays; the next Back leaves the room. With the predictive-Back flag on, Android skipped the rooms' own
# Back and the whole room closed over the open chat (12-22, enableOnBackInvokedCallback).
. "$HERE_LIB/lib_joybot.sh"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
through_intro; settle 3
chat_up() { vdump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "chat_input" | grep -qv '^0$'; }
vtap() {
    vdump
    python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" | while read -r x y; do adb shell input tap "$x" "$y"; echo "tap '$1' at $x,$y"; done
}
room() {   # room <door> <activity> <the name of Joybot's button>
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room "$1" >/dev/null 2>&1; settle 14
    tap_text "Got it" >/dev/null 2>&1; settle 1
    in_front "$2" || { res "FAIL $1: the room did not open"; shot "$1-not-open"; return; }
    # (the app's own view dump: uiautomator never answers while a look moves; the Avatar room's button opens a short card first)
    rm -f /tmp/v.xml; chat_up || { vtap "$3"; settle 8; }
    chat_up || { vtap "Talk to Joybot"; settle 8; }
    chat_up || { res "FAIL $1: Joybot's chat did not open"; shot "$1-no-chat"; return; }
    shot "$1-1-chat"
    local i stayed=no left=no
    for i in 1 2 3; do     # (the first Back may only put the keyboard away)
        key 4; settle 4
        in_front "$2" || { left=yes; break; }
        chat_up || { stayed=yes; break; }
    done
    shot "$1-2-back"
    [ "$stayed" = yes ] && res "PASS $1: Back closes the chat, the room stays" || res "FAIL $1: Back closed the room over the open chat (left: $left)"
    [ "$stayed" = yes ] || return
    key 4; settle 4
    in_front "$2" && res "FAIL $1: the next Back leaves the room" || res "PASS $1: the next Back leaves the room"
}
room avatar AvatarRoomActivity "Joybot: ask what you can do here"
room vislab VisLabActivity "=Joybot"
room textlab TextLabActivity "Joybot, your helper"
echo "script done"
