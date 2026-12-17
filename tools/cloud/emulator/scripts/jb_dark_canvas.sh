# L10a: dark-canvas contrast. Set the paper to a dark colour from the Paper sheet, shot the top bar, layer column, bottom bar. Judge by eye.
. "$HERE_LIB/lib_app.sh"
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_light_paper
tap_text "=Layers" >/dev/null 2>&1; settle 3; shot 00b_layers; list layers 60
tap_text "Paper" >/dev/null 2>&1; settle 3
shot 01_paper_sheet; list sheet 60
for i in 1 2 3 4 5; do swipe 1000 1337 60 1337 250 >/dev/null 2>&1; sleep 1; done; settle 2; shot 02a_row_scrolled
tap_text "Choose a custom paper" >/dev/null 2>&1; settle 3
shot 02_colour_dialog; list dialog 60
adb logcat -d | grep -E "FATAL EXCEPTION" | head -3
echo "script done"
