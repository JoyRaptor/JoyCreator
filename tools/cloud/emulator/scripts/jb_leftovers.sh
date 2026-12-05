# JoyBrush leftovers (12-05): symmetry line moves are Undo steps (JBX-04), a pen stroke on the line paints while a finger
# moves it (JBX-03), and the Export menu's Photoshop (PSD) and SVG rows really write their files (EXPORT-FORMATS).
# Starts JoyBrush directly (rooted shell; the activity is not exported). Every step lists what is on screen, so a missed
# needle shows what was there instead.
. "$HERE_LIB/lib_app.sh"
adb shell pm enable com.android.documentsui >/dev/null 2>&1
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_canvas
dump 00_canvas
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60

listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
undo() { tap_text "=Undo" || tap_text "Undo"; settle 2; }
redo() { tap_text "=Redo" || tap_text "Redo"; settle 2; }
# Back leaves JoyBrush; the panel closes by tapping its own button again (only when it is still open).
close_tools() { dump; if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Radial symmetry" | grep -qv '^0$'; then tap_text "Tools"; settle 2; fi; }

# ---- Symmetry on, from the Tools panel
tap_text "=Tools" || tap_text "Tools" || tap_text "Guides"; settle 3
shot 01_tools
listing 01_tools
tap_text "=Symmetry" || tap_text "Symmetry"; settle 2
shot 02a_tools_after_symmetry
close_tools
shot 02_symmetry_on
listing 02_symmetry_on

# The line starts upright through the middle of the screen. A finger on its body moves it.
W=1080; H=2220
case "$EMU_PROFILE" in tablet) W=$(adb shell wm size | sed -n 's/.* \([0-9]*\)x\([0-9]*\).*/\1/p'); H=$(adb shell wm size | sed -n 's/.* \([0-9]*\)x\([0-9]*\).*/\2/p');; esac
CX=$((W / 2)); CY=$((H / 2))
echo "screen ${W}x${H}, line expected at x=$CX"
adb shell input touchscreen swipe "$CX" "$CY" "$((CX + 260))" "$CY" 900; settle 2
shot 03_after_finger_drag
undo
shot 04_after_undo
redo
shot 05_after_redo
undo
shot 06_after_second_undo

# A pen stroke that starts on the line paints and leaves the line where it is (the software GPU draws the paint blank,
# so the picture can only show the line staying put).
adb shell input stylus swipe "$CX" "$((CY - 300))" "$((CX + 20))" "$((CY + 300))" 900; settle 2
shot 07_after_pen_on_line
undo
shot 08_after_pen_undo

# Symmetry off again so the exports below are a plain drawing.
tap_text "=Tools" || tap_text "Tools"; settle 3
tap_text "=Symmetry" || tap_text "Symmetry"; settle 2
close_tools

# ---- Export menu: the rows, then PSD and SVG through the system's save screen
open_export() {
    # The ⋯ menu lives in Joybot's panel since UI-JBRAND: Joybot, the Files group, Export…
    tap_text "Joybot"; settle 3
    listing joybot_panel 40
    tap_text "Files:" || tap_text "Files"; settle 2
    listing files_group 40
    tap_text "Export…"; settle 3
}
open_export
shot 10_export_menu
listing 10_export_menu 60

save_in_picker() {
    settle 5
    shot "$1_picker"
    listing "$1_picker" 40
    tap_text "=SAVE" || tap_text "=Save" || tap_text "SAVE"; settle 6
    shot "$1_after_save"
    listing "$1_after_save" 30
}
tap_text "Export as Photoshop (PSD)"; save_in_picker 11_psd
open_export
tap_text "Export as SVG"; save_in_picker 12_svg

echo "--- files written"
adb shell 'find /sdcard -name "*.psd" -o -name "*.svg" 2>/dev/null' | tee "$OUT/written.txt"
adb shell 'find /sdcard -name "*.psd" 2>/dev/null' | head -1 | while read -r f; do
    echo "PSD $f, first bytes:"; adb shell "head -c 26 '$f' | od -A d -t x1" | tee "$OUT/psd_head.txt"
    adb shell "ls -l '$f'"
done
adb shell 'find /sdcard -name "*.svg" 2>/dev/null' | head -1 | while read -r f; do
    echo "SVG $f:"; adb shell "head -c 400 '$f'" | tee "$OUT/svg_head.txt"
done
adb logcat -d | grep -i -E "JoyBrush|GuideHistory|Export" | tail -60 > "$OUT/logcat_tail.txt"
