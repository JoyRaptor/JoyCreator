# L10a: dark-canvas contrast. Set the paper to a dark colour from the Paper sheet, shot the top bar, layer column, bottom bar. Judge by eye.
. "$HERE_LIB/lib_app.sh"
. "$(dirname "${BASH_SOURCE[0]}")/jb_l2_common.sh" 2>/dev/null || . tools/cloud/emulator/scripts/jb_l2_common.sh
l2_big_heap
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_light_paper
tap_text "=Layers" >/dev/null 2>&1; settle 3; shot 00b_layers; list layers 60
tap_text "Paper" >/dev/null 2>&1; settle 3
shot 01_paper_sheet; list sheet 60
for i in $(seq 1 24); do swipe 1060 1337 20 1337 150 >/dev/null 2>&1; sleep 0.5; done; settle 2; shot 02a_row_scrolled
tap_text "Choose a custom paper" >/dev/null 2>&1; settle 3
shot 02_colour_dialog; list dialog 60
adb shell input tap 290 1918; settle 2; shot 03_black_chosen
tap_text "=Set" >/dev/null 2>&1; settle 3; shot 04_after_set
tap_text "Done: close the Paper" >/dev/null 2>&1; settle 3; shot 05_dark_canvas; list dark 60
tap_text "=Tools" >/dev/null 2>&1; settle 3; shot 06_tools_on_dark
adb logcat -d | grep -E "FATAL EXCEPTION" | head -3
echo "script done"
