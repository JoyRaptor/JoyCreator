# A picture of every old-style Studio menu, sheet and drawer, from the demo project. Each one starts from a freshly opened
# editor, so a menu that will not close cannot spoil the next. Results: $OUT/result.txt (SHOT / MISS per menu).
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
        adb shell input swipe 950 2095 250 2095 500; settle 1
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

editor; shot editor; dump editor
tool add_media tool_add_asset
if tap_text "Add image" >/dev/null 2>&1; then settle 3; shot add_image; res "SHOT add_image"; else res "MISS add_image"; fi
tool add_media2 tool_add_asset && { tap_text "Solid" >/dev/null 2>&1 && { settle 4; shot colour_picker; res "SHOT colour_picker"; } || res "MISS colour_picker"; }
tool speed tool_speed
tool flip tool_flip
tool canvas tool_canvas
tool filters tool_filter
tool settings tool_settings
tap_text "Visualizer settings" >/dev/null 2>&1 && { settle 3; shot visualizer_settings; res "SHOT visualizer_settings"; }
tool opacity tool_opacity
tool move tool_move
tool loop tool_loop
tool crop tool_crop
tool transitions tool_transitions
tool transcript tool_transcript
tool sprites tool_sprites
tool captions tool_captions

editor
adb shell input swipe 540 2095 540 1200 250; settle 4; shot all_tools; res "SHOT all_tools"
editor
dump >/dev/null
XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_soft_snap")
if [ -n "$XY" ]; then adb shell input swipe $XY $XY 900; settle 4; shot snapping; res "SHOT snapping"; else res "MISS snapping"; fi
editor
tool_xy=$(strip_xy tool_duplicate) && { adb shell input tap $tool_xy; settle 3; }
dump >/dev/null
XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_undo")
if [ -n "$XY" ]; then adb shell input swipe $XY $XY 900; settle 4; shot history; res "SHOT history"; key 4; settle 2; adb shell input tap $XY; settle 4; else res "MISS history"; fi
editor; adb shell input swipe 30 1655 30 1655 900; settle 4; shot lane_menu; res "SHOT lane_menu"
editor; dump >/dev/null
XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "time_current")
if [ -n "$XY" ]; then adb shell input tap $XY; settle 4; shot jump_to_time; res "SHOT jump_to_time"; fi
# a clip's drawer and a text's drawer, as the newer family to compare against
editor; adb shell input tap 750 1840; settle 1; adb shell input tap 750 1840; settle 4; shot clip_drawer; res "SHOT clip_drawer"
tap_text "Transform" >/dev/null 2>&1; settle 2
XY=$(dump >/dev/null; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Blend")
if [ -n "$XY" ]; then adb shell input tap $XY; settle 3; shot blend_tab; tap_text "Normal" >/dev/null 2>&1; settle 3; shot blend_menu; res "SHOT blend_menu"; fi
adb logcat -d -s AndroidRuntime:E | tail -20
echo "script done"
