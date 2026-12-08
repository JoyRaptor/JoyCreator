# Shared helpers for the keyboard checks on the real routes (rows 42-53 JoyBrush, 115-119 Joybot chat).
# Sourced by the kbd_brush_chat_* scripts; not a run on its own.
. "$HERE_LIB/lib_app.sh"
KB_COMMON=1
adb shell settings put secure show_ime_with_hard_keyboard 1
adb logcat -c
ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 5; }
list_ui() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -70 > "$OUT/list_$1.txt"; }
say() { echo "$*"; echo "$*" >> "$OUT/real.txt"; }

# A moving Joybot can make uiautomator give up, which would leave the LAST dump in place: remove it first and retry.
dump() {
    local i
    for i in 1 2 3 4; do
        rm -f /tmp/ui.xml
        adb shell rm -f /sdcard/ui.xml
        adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml 2>/dev/null && break
        sleep 1
    done
    [ -n "${1:-}" ] && cp /tmp/ui.xml "$OUT/ui_$1.xml"
}
# turn_to <0|1>: really turn (setting the same value again does nothing after an app restart)
turn_to() { rot $((1 - $1)); rot "$1"; }
# big_heap: this emulator image allows an app 16 MB, so TextLab and Avatar die of memory. Give it what a phone has.
big_heap() {
    adb shell "setprop dalvik.vm.heapgrowthlimit 384m; setprop dalvik.vm.heapsize 512m; setprop sys.boot_completed 0; stop; start"
    local i
    for i in $(seq 1 60); do
        [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break
        sleep 3
    done
    settle 15
    adb shell wm dismiss-keyguard; key 82; settle 3
}

kbd_up() { adb shell dumpsys input_method | grep -q 'mInputShown=true'; }
close_kbd() { kbd_up && { key 4; settle 2; }; }

# box_point <n|last|id:xxx>: centre of the n-th EditText on screen (0 based), or the last, or the one with that id
box_point() {
    dump
    python3 - /tmp/ui.xml "${1:-0}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
want = sys.argv[2]
boxes = []
for n in root.iter("node"):
    if want.startswith("id:"):
        if n.get("resource-id", "").endswith("/" + want[3:]):
            boxes.append(n)
    elif n.get("class", "").endswith("EditText"):
        boxes.append(n)
if not boxes:
    sys.exit(0)
i = len(boxes) - 1 if want == "last" or want.startswith("id:") else int(want)
if i >= len(boxes):
    sys.exit(0)
x0, y0, x1, y1 = map(int, re.findall(r"\d+", boxes[i].get("bounds")))
print((x0 + x1) // 2, (y0 + y1) // 2)
PY
}
note_kbd() {
    say "$1: $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1)"
    shot "$1"
}
# typing <name> [box]: tap into the box, picture with the keyboard up
typing() {
    local xy
    xy=$(box_point "${2:-0}")
    if [ -z "$xy" ]; then say "$1: NO TEXT BOX FOUND"; shot "$1_nobox"; list_ui "$1"; return 1; fi
    shot "$1_before"
    adb shell input tap $xy
    settle 4
    note_kbd "$1"
    list_ui "$1_typing"
}
# done_box: close the keyboard, then the pop-up or panel
done_box() { close_kbd; key 4; settle 2; }
finish_script() {
    adb logcat -d -s AndroidRuntime:E > "$OUT/logcat_crash.txt"
    cat "$OUT/real.txt"
    grep -q "FATAL EXCEPTION" "$OUT/logcat_crash.txt" && echo "CRASH: see logcat_crash.txt"
}
