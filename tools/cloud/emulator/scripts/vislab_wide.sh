# TAB-1, VisLab on wide windows: the room, its editor and Joybot's chat, upright and sideways (tablet; the phone profile
# gives the Note 9's upright and sideways sizes). The room draws all the time, so nothing here reads the screen with
# uiautomator: buttons are pressed and places read through the debug build's JoybotWriteProbe. A moving look crashed
# the whole tablet emulator (12-05: "Can't find service: activity" 12 s in), so the room opens with the look held still
# and the screen runs at half the pixels (the same dp, so the same layout). Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

turn() { adb shell settings put system user_rotation "$1"; settle 8; }
probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
# (adb shell runs the line through the device's shell: labels with spaces go in single quotes inside)
press() { probe --es do press --es label "'$1'"; adb logcat -d -s JoybotProbe:I | grep "PROBE press" | tail -1 | sed 's/.*PROBE /== /'; settle "${2:-3}"; }
state() { probe --es do state; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | sed "s/.*PROBE /== $1: /"; }
shape() { probe --es do state >/dev/null; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | python3 -c "
import re, sys
m = re.search(r'window=(\d+)x(\d+)', sys.stdin.read())
print('unknown' if not m else ('wide' if int(m.group(1)) > int(m.group(2)) else 'tall'))"; }
go() { turn 0; [ "$(shape)" = "$1" ] || turn 1; echo "shape now: $(shape)"; }
# look <name>: a picture, and where everything in the room is
look() {
    shot "$1"
    echo "-- views $1"
    adb logcat -c
    probe --es do views
    adb logcat -d -s JoybotProbe:I | grep "PROBE view" | sed 's/.*PROBE view /   /'
}

TALL_COLUMN="Tall column: the looks sit under the picture only"
BESIDE="Drawer beside the picture (off: along the bottom)"

through_intro
settle 3
# half the pixels, the same dp
read -r W H < <(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //; s/x/ /')
D=$(adb shell wm density | tail -1 | tr -d '\r' | sed 's/.*: //')
adb shell wm size "$((W / 2))x$((H / 2))"
adb shell wm density "$((D / 2))"
settle 8
adb shell wm size; adb shell wm density
adb shell settings put system accelerometer_rotation 0
probe --es do watch
adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" --ez vislab_still true
settle 20
state opened

for SHAPE in wide tall; do
    echo "######## $SHAPE"
    go "$SHAPE"
    settle 4
    look "${SHAPE}_room"
    press "Open the editor" 5
    look "${SHAPE}_editor"
    press "Palette and brand colours" 3
    look "${SHAPE}_editor_colours"
    press "The pieces this look is built from" 3
    press "Joybot" 8
    state "${SHAPE}_chat"
    look "${SHAPE}_editor_chat"
    key KEYCODE_BACK; settle 5          # Joybot's chat closes first
    look "${SHAPE}_chat_closed"
    if [ "$SHAPE" = wide ]; then        # the wide-window switches (nothing to press on an older build)
        press "$TALL_COLUMN" 4
        look "${SHAPE}_column"
        press "Joybot" 8
        look "${SHAPE}_column_chat"
        key KEYCODE_BACK; settle 5
        press "$TALL_COLUMN" 3
        press "$BESIDE" 4
        look "${SHAPE}_dropped"
        press "$BESIDE" 4
        look "${SHAPE}_beside_again"
    fi
    key KEYCODE_BACK; settle 4          # the editor closes
    look "${SHAPE}_editor_closed"
    adb shell service check activity | grep -q ": found" || dead_device "$SHAPE"
done
adb shell settings put system user_rotation 0
adb logcat -d -s JoybotProbe:I AndroidRuntime:E | tail -30
echo "script done"
