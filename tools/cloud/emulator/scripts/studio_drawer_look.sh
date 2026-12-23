# Pictures of the small tool drawers, upright and sideways, and one tap on each to show the chosen state.
# Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
editor() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 14
    tap_text "Got it" >/dev/null 2>&1 && settle 2
}
# where a bottom-strip tool is, swiping the strip until it shows: xy of the node whose label or id is exactly $1
strip_xy() {
    local i xy
    for i in 1 2 3 4 5 6 7 8 9; do
        dump >/dev/null
        xy=$(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
k = sys.argv[1].lower()
H = 0
ns = []
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    b = list(map(int, re.findall(r'\d+', n.get('bounds', ''))))
    if len(b) == 4: ns.append((n, b)); H = max(H, b[3])
for n, b in ns:
    if (n.get('text', '').lower() == k or n.get('content-desc', '').lower() == k or n.get('resource-id', '').lower().endswith('/' + k)) \
            and b[1] > H * 0.85 and b[2] - b[0] > 20 and b[3] > b[1]:
        print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2); break
PY
)
        [ -n "$xy" ] && { echo "$xy"; return 0; }
        adb shell input swipe 950 2112 250 2112 600; settle 1
    done
    return 1
}
# tool <shot name> <tool id or label>
tool() {
    editor
    local xy; xy=$(strip_xy "$2") || { res "MISS $1: no tool '$2'"; shot "miss_$1"; return 1; }
    adb shell input tap $xy; settle 4; shot "$1"; dump "$1"; res "SHOT $1"
}

through_intro; settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')
echo "project: $PID"; [ -n "$PID" ] || { res "FAIL no demo project"; exit 1; }

tool loop tool_loop && {
    # the drawer's own "Loop" chip (the strip has a "Loop" too, lower down)
    dump >/dev/null
    XY=$(python3 -c '
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if n.get("resource-id", "").endswith("/loop_mode_normal"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds"))); print((x0 + x1) // 2, (y0 + y1) // 2)
')
    [ -n "$XY" ] && { adb shell input tap $XY; settle 3; shot loop_on; res "SHOT loop_on"; } || res "MISS loop_on"
}
tool move tool_move
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 6
editor; shot editor_sideways
xy=$(strip_xy tool_loop) && { adb shell input tap $xy; settle 4; shot loop_sideways; res "SHOT loop_sideways"; }
adb shell settings put system user_rotation 0; settle 3
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
