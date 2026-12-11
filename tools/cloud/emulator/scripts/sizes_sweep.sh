# TAB-c (12-10): every room at four sizes, a shot each, for the four-size screenshot list
# (tasks/screens/sizes-20261210/ and tasks/jobs/TAB-1_every_screen_size.md).
#   phone_up    1080x2220 @315 upright (the Note 9 as the owner uses it, ~548 dp wide)
#   phone_side  the same, turned sideways
#   tab_up      1848x2960 @320 upright (Tab S8 Ultra-like, ~924 dp wide)
#   tab_side    the same, turned sideways (~1480 dp wide)
# Emulator only: wm size / density and the rotation settings are put back on exit.
# One run of all four sizes is over the 600 s script limit, so each size is its own script: this one does phone_up,
# sizes_sweep_phone_side / sizes_sweep_tab / sizes_sweep_tab_side set SIZES and source this file. Run them as
# sizes_sweep,sizes_sweep_phone_side,sizes_sweep_tab,sizes_sweep_tab_side.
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
    adb shell wm user-rotation free >/dev/null 2>&1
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

# turn <0|1>: lock the display that way round (wm user-rotation where it exists, the settings as well)
turn() {
    adb shell settings put system accelerometer_rotation 0
    adb shell settings put system user_rotation "$1"
    adb shell wm user-rotation lock "$1" >/dev/null 2>&1
}
# size <name>: set the window size and rotation; logs what the display really is
size() {
    case "$1" in
        phone_up)   adb shell wm size 1080x2220; adb shell wm density 315; turn 0 ;;
        phone_side) adb shell wm size 1080x2220; adb shell wm density 315; turn 1 ;;
        tab_up)     adb shell wm size 1848x2960; adb shell wm density 320; turn 0 ;;
        tab_side)   adb shell wm size 1848x2960; adb shell wm density 320; turn 1 ;;
    esac
    settle 6
    echo "== size $1: $(adb shell wm size | tr -d '\r' | tail -1), $(adb shell wm density | tr -d '\r' | tail -1), \
$(adb shell dumpsys window displays | grep -m1 -oE 'mCurrentRotation=[A-Z_0-9]+|cur=[0-9]+x[0-9]+' | tr '\n' ' ')"
}

# room <name> <activity-substring> <command...>: open the room fresh, shot it, note what was in front
room() {
    local name="$1" want="$2"; shift 2
    stop
    "$@"
    # Closing the app hands the screen to the launcher, which turns it upright again (run 48715688167: the display went
    # back to portrait at each force-stop and the app reopened upright). Turn it again with the room in front.
    case "$SIZE" in *_side) turn 1; settle 6 ;; esac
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
          settle 10; }
open_lobby()    { launch_app; settle 10; }
open_library()  { start com.fadcam.MainActivity --es open_overlay library; }
open_settings() { start com.fadcam.MainActivity --es open_overlay settings; }
open_capture()  { start com.fadcam.MainActivity --ei navigate_to_tab 0; }
# Sideways the lobby's "demo project" words were not found (run 48713232378): reach it with the Carry on button too.
open_studio()   { launch_app; settle 10
                  tap_text "demo project" >/dev/null 2>&1 || tap_text "Carry on" >/dev/null 2>&1 || tap_text "Start one" >/dev/null 2>&1
                  settle 16; for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done; }
open_joybrush() { start cc.joycreator.joybrush.android.JoyBrushActivity; settle 4; }
open_vislab()   { start com.fadcam.vislab.room.VisLabActivity --ez vislab_still true; }
open_textlab()  { start cc.joycreator.textlab.TextLabActivity; settle 3; }
open_avatar()   { start cc.joycreator.avatar.AvatarRoomActivity; }

through_intro
settle 4
popups

for SIZE in ${SIZES:-phone_up}; do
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
