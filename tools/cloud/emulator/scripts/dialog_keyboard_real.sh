# UI-DIALOGS keyboard check on the real screens whose text box is NOT a pop-up (so the bench cannot show them):
# JoyBrush's Ask Joybot box and layer name, TextLab's words box and Save as, Studio's project rename and on-picture
# text. Each: open it, tap into the box, picture with the keyboard up. real.txt says whether the keyboard came.
. "$HERE_LIB/lib_app.sh"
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
list_ui() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60 > "$OUT/list_$1.txt"; }

box_point() {
    dump
    python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for n in root.iter("node"):
    if n.get("class", "").endswith("EditText"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x0 + x1) // 2, (y0 + y1) // 2)
        break
PY
}
note_kbd() { echo "$1: $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1)" >> "$OUT/real.txt"; shot "$1"; }
typing() {
    local xy
    xy=$(box_point)
    if [ -z "$xy" ]; then echo "$1: NO TEXT BOX FOUND" >> "$OUT/real.txt"; shot "$1_nobox"; list_ui "$1"; return; fi
    adb shell input tap $xy
    settle 4
    note_kbd "$1"
}
close_kbd() { adb shell dumpsys input_method | grep -q 'mInputShown=true' && { key 4; settle 2; }; }

# ── JoyBrush ──
for side in 0 1; do
    s=$([ $side = 0 ] && echo up || echo side)
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
    settle 12
    rot $side
    tap_text "Joybot" >/dev/null 2>&1; settle 3
    list_ui "jb_panel_$s"
    typing "jb_ask_$s"
    close_kbd; key 4; settle 2
    tap_text "=Layers" >/dev/null 2>&1; settle 3
    list_ui "jb_layers_$s"; shot "jb_layers_open_$s"
    tap_text "Layer 1" >/dev/null 2>&1; settle 3
    typing "jb_layer_name_$s"
    close_kbd; key 4; settle 1
done
rot 0

# ── TextLab (upright only) ──
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/cc.joycreator.textlab.TextLabActivity" >/dev/null
settle 15
typing textlab_words
settle 5; shot textlab_words_later
close_kbd

# ── Studio (a picture of its own moving keeps uiautomator from settling: fixed points on the 1080x2220 phone) ──
adb shell am force-stop "$PKG"
through_intro
settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 10
tap_text "Untitled" >/dev/null 2>&1; settle 4
shot studio_rename_closed
adb shell input tap 450 1780; settle 5; note_kbd studio_rename_project
close_kbd; key 4; settle 2
tap_text "=Add" >/dev/null 2>&1; settle 3
list_ui studio_add; shot studio_add_menu
tap_text "Add text" >/dev/null 2>&1 || tap_text "=Text" >/dev/null 2>&1; settle 5
shot studio_text_added; list_ui studio_text
note_kbd studio_picture_text
adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
cat "$OUT/real.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
exit 0
