# Helpers for the kbd_labs_* keyboard checks (TextLab, VisLab, Avatar Studio, SpriteLab). Sourced, not run on its own.
. "$HERE_LIB/lib_app.sh"
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb logcat -c

rot() { adb shell settings put system user_rotation "$1"; settle 6; }
# lib.sh's dump keeps the previous tree when uiautomator gives up on a moving screen: start empty and try again.
dump() {
    local i
    rm -f /tmp/ui.xml
    for i in 1 2 3 4 5 6; do
        adb shell rm -f /sdcard/ui.xml
        adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml 2>/dev/null && break
        echo "dump: try $i gave nothing" >&2
    done
    [ -n "${1:-}" ] && cp /tmp/ui.xml "$OUT/ui_$1.xml"
    return 0
}
has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
# go <needle> [settle] [n]: tap it, or say so and keep a picture and the list
go() {
    if tap_text "$1" "${3:-0}"; then settle "${2:-3}"; return 0; fi
    local f
    f=$(echo "$1" | tr -c 'A-Za-z0-9' _ | cut -c1-20)
    echo "MISSING: $1" | tee -a "$OUT/real.txt"
    shot "missing_$f"; list_ui "missing_$f"
    return 1
}
# find_down <needle> <x> <y0> <y1> [tries]: swipe a panel up until the node is on screen
find_down() {
    local i
    for i in $(seq 1 "${5:-10}"); do
        has "$1" && return 0
        swipe "$2" "$3" "$2" "$4" 400
        settle 1
    done
    return 1
}
# screen size as the app sees it now (turned or not)
screen_w() { [ "$SIDE" = side ] && echo 2220 || echo 1080; }
screen_h() { [ "$SIDE" = side ] && echo 1080 || echo 2220; }
list_ui() {
    dump "$1"
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/list_$1.txt"
    echo "--- ui $1"
    head -"${2:-60}" "$OUT/list_$1.txt"
}
kbd_up() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
close_kbd() { kbd_up && { key 4; settle 2; }; }

# box_point [n]: the centre of the n-th EditText on screen (default 0; -1 = last)
box_point() {
    dump
    python3 - /tmp/ui.xml "${1:-0}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
pts = []
for n in root.iter("node"):
    if n.get("class", "").endswith("EditText"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if x1 > x0 and y1 > y0:
            pts.append(((x0 + x1) // 2, (y0 + y1) // 2, (x0, y0, x1, y1)))
if pts:
    try:
        p = pts[int(sys.argv[2])]
    except IndexError:
        sys.exit(0)
    print(p[0], p[1])
PY
}

# judge <row> <up|side> [n]: tap into the n-th text box, wait, record whether the keyboard is up and take the picture
judge() {
    local row="$1" side="$2" xy name
    name="row$(printf '%03d' "$row")_$side"
    # sideways, a box that raised the keyboard by itself is already in Android's full-screen typing view: tapping
    # where the tree says the box is would hit a key
    if [ "$side" = side ] && kbd_up; then
        echo "$name: keyboard already up mInputShown=true" | tee -a "$OUT/real.txt"
        shot "$name"
        return 0
    fi
    xy=$(box_point "${3:-0}")
    if [ -z "$xy" ]; then
        echo "$name: NO TEXT BOX FOUND" | tee -a "$OUT/real.txt"
        shot "${name}_nobox"; list_ui "${name}_nobox"
        return 1
    fi
    shot "${name}_before"
    adb shell input tap $xy
    settle 4
    echo "$name: box at $xy $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1)" | tee -a "$OUT/real.txt"
    shot "$name"
    dump "$name"
    return 0
}

# leave: close the keyboard and then the pop-up or sheet
leave() { close_kbd; key 4; settle 3; }

finish() {
    adb shell settings put system user_rotation 0
    adb logcat -d -s AndroidRuntime:E > "$OUT/crash_log.txt"
    cat "$OUT/real.txt" 2>/dev/null
    grep -q "FATAL EXCEPTION" "$OUT/crash_log.txt" && { echo "CRASH:"; head -40 "$OUT/crash_log.txt"; }
    echo "script done"
}
