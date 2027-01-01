# The lobby as one page of panels (owner, 2027-01-01): empty, a panel opened and back, a corner opened and back, a finger
# held on a panel, the search, two fingers, sideways, with a project in it, and the biggest text. Shots, and the labels.
. "$HERE_LIB/lib_app.sh"
ORIG_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
trap 'adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"; adb shell settings put system user_rotation "${ORIG_ROT:-0}"; adb shell settings put system font_scale 1.0' EXIT
where() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
labels() { dump "$1"; echo "== $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40; }
# middle <label>: "x y" of the view with this label
middle() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot empty
labels empty
adb logcat -d -s AndroidRuntime:E | head -40

# a finger on a panel: it takes room from its neighbours
P=$(middle "JoyBrush: Paint"); echo "JoyBrush at $P"
if [ -n "$P" ]; then set -- $P
    adb shell input swipe "$1" "$2" "$1" "$2" 500 & sleep 0.45; shot finger_on_panel; wait
    settle 4; shot joybrush_open; where
    key 4; sleep 0.25; shot coming_back; settle 3; shot back_1; where
fi
# each room, in and out
for room in "Studio: Cut" "Capture: Film" "Avatar: Bring" "TitleScreen: Film" "Sprite Lab: Make" "MusicScape: See" "Library: All"; do
    P=$(middle "$room"); echo "$room at $P"; [ -n "$P" ] || continue
    adb shell input tap $P; settle 5
    shot "in_$(echo "$room" | cut -d: -f1 | tr -d ' ')"; where
    for _ in 1 2 3; do labels check >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "MusicScape: " | grep -qv '^0$' && break; key 4; settle 3; done
done
shot after_all
# the corner
P=$(middle "JoyBrush: New"); [ -n "$P" ] && { adb shell input tap $P; settle 6; shot new_painting; where; key 4; settle 4; shot after_new; }
# the search still comes down
swipe 540 900 540 1700 200; settle 3; shot search; key 4; settle 1; key 4; settle 2
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; settle 6; shot sideways
adb shell settings put system user_rotation 0; settle 5
adb shell settings put system font_scale 1.3; settle 6; shot big_text
adb shell settings put system font_scale 1.0; settle 5
shot last
labels last
adb logcat -d -s AndroidRuntime:E | head -60
