# Helpers for the kbd_labs_* keyboard checks (TextLab, VisLab, Avatar Studio, SpriteLab). Sourced, not run on its own.
. "$HERE_LIB/lib_app.sh"
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb logcat -c

rot() { adb shell settings put system user_rotation "$1"; settle 6; }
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
