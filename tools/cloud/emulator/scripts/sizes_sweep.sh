# TAB-c (12-10): every room at four sizes, a shot each, for the four-size screenshot list
# (tasks/screens/sizes-20261210/ and tasks/jobs/TAB-1_every_screen_size.md).
#   phone_up    1080x2220 @315 upright (the Note 9 as the owner uses it, ~548 dp wide)
#   phone_side  the same, turned sideways
#   tab_up      1848x2960 @320 upright (Tab S8 Ultra-like, ~924 dp wide)
#   tab_side    the same, turned sideways (~1480 dp wide)
# Emulator only: wm size / density and the rotation settings are put back on exit.
# Shots: <room>_<size>.png. reached.txt says, per room and size, which activity was in front (NOT REACHED when the
# room's activity was not, never silently skipped). Judge the pictures by eye.
. "$HERE_LIB/lib_app.sh"

REACHED="$OUT/reached.txt"
: > "$REACHED"

ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_all() {
    adb shell wm size 1080x2220
    adb shell wm density 315
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_all EXIT

snap() {
    local f="$OUT/$1.png"
    adb exec-out screencap -p > "$f"
    echo "snap $f ($(stat -c %s "$f") bytes)"
    [ -s "$f" ] || { rm -f "$f"; dead_device "snap $1"; }
}
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
popups() { for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done; }
stop() { adb shell am force-stop "$PKG"; settle 2; }

# size <name>: set the window size and rotation
size() {
    adb shell settings put system accelerometer_rotation 0
    case "$1" in
        phone_up)   adb shell wm size 1080x2220; adb shell wm density 315; adb shell settings put system user_rotation 0 ;;
        phone_side) adb shell wm size 1080x2220; adb shell wm density 315; adb shell settings put system user_rotation 1 ;;
        tab_up)     adb shell wm size 1848x2960; adb shell wm density 320; adb shell settings put system user_rotation 0 ;;
        tab_side)   adb shell wm size 1848x2960; adb shell wm density 320; adb shell settings put system user_rotation 1 ;;
    esac
    settle 6
    echo "== size $1: $(adb shell wm size | tr -d '\r' | tail -1), $(adb shell wm density | tr -d '\r' | tail -1)"
}

# room <name> <activity-substring> <command...>: open the room fresh, shot it, note what was in front
room() {
    local name="$1" want="$2"; shift 2
    stop
    "$@"
    popups
    local f; f=$(front)
    if echo "$f" | grep -q "$want"; then
        echo "$name $SIZE: $f" >> "$REACHED"
    else
        echo "NOT REACHED: $name $SIZE (in front: $f)" | tee -a "$REACHED"
    fi
    snap "${name}_${SIZE}"
}

# The rooms are not exported: the emulator shell is rooted, so su first, plain am as the fallback.
start() { local a="$1"; shift
          adb shell su 0 am start -n "$PKG/$a" "$@" >/dev/null 2>&1 || adb shell am start -n "$PKG/$a" "$@" >/dev/null 2>&1
          settle 12; }
open_lobby()    { launch_app; settle 12; }
open_library()  { start com.fadcam.MainActivity --es open_overlay library; }
open_settings() { start com.fadcam.MainActivity --es open_overlay settings; }
open_capture()  { start com.fadcam.MainActivity --ei navigate_to_tab 0; }
open_studio()   { launch_app; settle 10; tap_text "demo project" >/dev/null 2>&1 || tap_text "Start one" >/dev/null 2>&1; settle 18
                  for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done; }
open_joybrush() { start cc.joycreator.joybrush.android.JoyBrushActivity; settle 4; }
open_vislab()   { start com.fadcam.vislab.room.VisLabActivity --ez vislab_still true; }
open_textlab()  { start cc.joycreator.textlab.TextLabActivity; settle 3; }
open_avatar()   { start cc.joycreator.avatar.AvatarRoomActivity; }

through_intro
settle 4
popups

for SIZE in phone_up phone_side tab_up tab_side; do
    size "$SIZE"
    room lobby    com.fadcam.MainActivity                 open_lobby
    room library  com.fadcam.MainActivity                 open_library
    room settings com.fadcam.MainActivity                 open_settings
    room capture  com.fadcam.MainActivity                 open_capture
    room studio   FaditorEditorActivity                   open_studio
    room joybrush JoyBrushActivity                        open_joybrush
    room vislab   VisLabActivity                          open_vislab
    room textlab  TextLabActivity                         open_textlab
    room avatar   AvatarRoomActivity                      open_avatar
done

stop
restore_all
trap - EXIT
adb logcat -d -s AndroidRuntime:E | tail -30
echo "sizes sweep done; see reached.txt"
