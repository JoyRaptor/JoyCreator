# Shared helpers for the kbd_shell_* scripts (keyboard check on the real routes of Library, Settings, the older
# recorder screens, the video player, new project and the screen annotation tools). Sourced, never run on its own.
. "$HERE_LIB/lib_app.sh"
adb shell settings put secure show_ime_with_hard_keyboard 1
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
trap 'adb shell settings put system user_rotation 0' EXIT

say() { echo "$*" | tee -a "$OUT/res.txt"; }
rot() { adb shell settings put system user_rotation "$1"; settle 5; }
list_ui() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80 > "$OUT/list_$1.txt"; }
has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }

# scroll_tap <needle> [swipes]: swipe up until it is on screen, then tap it
scroll_tap() {
    local i xy
    for i in $(seq 0 "${2:-9}"); do
        dump
        xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0)
        # MAXY: a target under a bottom dock is not tappable yet, keep scrolling
        if [ -n "$xy" ] && [ "${xy#* }" -le "${MAXY:-2125}" ]; then
            adb shell input tap $xy; echo "tap '$1' at $xy"; settle 3; return 0
        fi
        swipe 540 1500 540 800 500; settle 1.5
    done
    say "scroll_tap: '$1' not found"
    shot "missing"; list_ui "missing_$SHOTN"
    return 1
}

# box_point [n]: centre of the n-th text box on screen
box_point() {
    dump
    python3 - /tmp/ui.xml "${1:-0}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
boxes = []
for n in root.iter("node"):
    c = n.get("class", "")
    if c.endswith("EditText") or c.endswith("AutoCompleteTextView"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if x1 > x0 and y1 > y0:
            boxes.append(((x0 + x1) // 2, (y0 + y1) // 2))
k = int(sys.argv[2])
if k < len(boxes):
    print(*boxes[k])
PY
}
kbd_up() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
close_kbd() { kbd_up && { key 4; settle 2; }; }
note_kbd() {
    local shown
    shown=$(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1)
    say "$1: $shown"
    shot "$1"
    # KBD-r: with the keyboard up, judge the focused box and the answer buttons against the keyboard's top edge
    if [ "$shown" = "mInputShown=true" ]; then
        dump
        adb shell dumpsys window windows > /tmp/win.txt 2>/dev/null
        cp /tmp/win.txt "$OUT/win_$1.txt"
        python3 "$HERE_LIB/kbd_overlap.py" /tmp/ui.xml /tmp/win.txt "$1" "$OUT/faults.txt" ${KBD_PLANT:+plant} | tee -a "$OUT/res.txt"
    fi
}
# typing <label> [n]: tap into the n-th box, wait, picture
typing() {
    local xy
    xy=$(box_point "${2:-0}")
    if [ -z "$xy" ]; then say "$1: NO TEXT BOX FOUND"; echo "$1: route not reached (no text box on screen)" >> "$OUT/noroute.txt"; shot "$1_nobox"; list_ui "$1"; return 1; fi
    adb shell input tap $xy
    say "$1: tapped box at $xy"
    settle 4
    note_kbd "$1"
}
# check <row> [n]: upright then sideways on the box that is on screen now; ends upright with the keyboard closed
check() {
    typing "${1}_up" "${2:-0}" || return 1
    close_kbd
    if [ -z "${NO_SIDE:-}" ]; then
        rot 1
        typing "${1}_side" "${2:-0}"
        close_kbd
        rot 0
    fi
    return 0
}

fresh_main() { adb shell am force-stop "$PKG"; settle 2; adb shell am start -n "$PKG/com.fadcam.MainActivity" "$@" >/dev/null; settle 7; }
# hub <part of the row's words>: Settings, then that row
hub() { fresh_main --es open_overlay settings; MAXY=1780 scroll_tap "$1" 14; settle 2; }

# seed_recordings <n>: short real videos in the app's own camera folder
seed_recordings() {
    adb shell "screenrecord --time-limit 12 --size 640x360 /sdcard/seed.mp4" &
    local i
    for i in 1 2 3 4 5 6; do swipe 540 1500 540 600 300; swipe 540 600 540 1500 300; done
    wait
    adb shell "ls -l /sdcard/seed.mp4"
    local dir="/sdcard/Android/data/$PKG/files/FadCam/Camera/Back"
    adb shell mkdir -p "$dir"
    for i in $(seq 1 "${1:-2}"); do
        adb shell cp /sdcard/seed.mp4 "$dir/FadCam_Back_20261201_10_0${i}_00AM.mp4"
    done
    adb shell "ls -l $dir"
}

finish() {
    adb logcat -d -s AndroidRuntime:E > "$OUT/fatal.txt"
    cat "$OUT/res.txt"
    grep -q "FATAL EXCEPTION" "$OUT/fatal.txt" && { echo "CRASH: see fatal.txt"; grep -A30 "FATAL EXCEPTION" "$OUT/fatal.txt" | head -60; }
    # KBD-r: a box or answer button under the keyboard fails the script (pictures and window dumps stay in $OUT)
    if [ -s "$OUT/faults.txt" ]; then echo "KEYBOARD OVERLAP FAULTS:"; cat "$OUT/faults.txt"; exit 1; fi
    # a row whose box was never reached judged nothing: that is the script's failure, not a pass
    if [ -s "$OUT/noroute.txt" ]; then echo "ROUTE NOT REACHED:"; cat "$OUT/noroute.txt"; exit 2; fi
    return 0
}
