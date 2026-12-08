# UI-DIALOGS keyboard check on the bench (DialogBenchActivity, debug only): open each pop-up or sheet that has a text
# box, tap into the box, and take a picture with the keyboard up. kinds.txt says for each whether the keyboard came.
adb shell settings put secure show_ime_with_hard_keyboard 1
adb logcat -c

# The first (or, with $1=last, the last) text box on screen as "x y".
box_point() {
    dump
    python3 - /tmp/ui.xml "${1:-first}" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
boxes = [n for n in root.iter("node") if n.get("class", "").endswith("EditText")]
if boxes:
    n = boxes[-1] if sys.argv[2] == "last" else boxes[0]
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
    print((x0 + x1) // 2, (y0 + y1) // 2)
PY
}

typing() {   # $1 = name of the shot
    local xy shown
    xy=$(box_point "${2:-first}")
    if [ -z "$xy" ]; then echo "$1: NO TEXT BOX FOUND" >> "$OUT/kinds.txt"; shot "$1_nobox"; return; fi
    adb shell input tap $xy
    settle 4
    shown=$(adb shell dumpsys input_method | grep -o "mInputShown=[a-z]*" | head -1)
    echo "$1: $shown" >> "$OUT/kinds.txt"
    shot "$1"
}

for side in 0 1; do
    name=$([ $side = 0 ] && echo up || echo side)
    for k in name form sheet_name sheet_number sheet_rename sheet_confirm sheet_studio; do
        adb shell am force-stop "$PKG"
        adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" --es side "$side" >/dev/null
        settle 7
        shot "${k}_${name}_closed"
        typing "${k}_${name}"
        # the tall form: the lowest box too, the one a keyboard would cover first
        if [ "$k" = form ]; then typing "${k}_${name}_lastbox" last; fi
    done
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind jb_refuse --es side "$side" >/dev/null
    settle 4
    shot "banner_${name}"
done
adb shell am force-stop "$PKG"
adb logcat -d -s DialogBench AndroidRuntime:E > "$OUT/logcat.txt"
cat "$OUT/kinds.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && { echo "CRASH: see logcat.txt"; exit 1; }
exit 0
