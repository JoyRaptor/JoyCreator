# L10a / BRD (12-16): JoyBrush boards on the emulator: Image, Animation, Sprite and Tile boards made from Tools, a shot of
# the canvas chrome after each (board strip, weighted frame strip, Sprite grid, Tile arming), then the Boards list.
# Starts JoyBrush directly (rooted shell; the activity is not exported). The emulator draws live paint blank (software GPU):
# judge the CHROME (buttons, strips, contrast on the dark canvas), not strokes. Every step lists what is on screen.
. "$HERE_LIB/lib_app.sh"
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
adb shell pm enable com.android.documentsui >/dev/null 2>&1
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_canvas; list 00_canvas 50

make_board() {   # $1 = row in Tools ("Image board"), $2 = tag, $3 = extra fields to type (columns), drag x0 y0 x1 y1
    tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3
    tap_text "=$1" >/dev/null 2>&1 || tap_text "$1" >/dev/null 2>&1 || { echo "no row $1"; list "tools_$2" 40; }
    settle 3; shot "${2}_placing"
    swipe "$4" "$5" "$6" "$7" 600; settle 3
    shot "${2}_form"; list "${2}_form" 30
    if [ -n "$3" ]; then
        tap_text "=Columns" >/dev/null 2>&1; settle 1; adb shell input keyevent KEYCODE_MOVE_END; for _ in 1 2 3; do adb shell input keyevent KEYCODE_DEL; done; adb shell input text "$3"; settle 1
        tap_text "=Rows" >/dev/null 2>&1; settle 1; adb shell input keyevent KEYCODE_MOVE_END; for _ in 1 2 3; do adb shell input keyevent KEYCODE_DEL; done; adb shell input text "$3"; settle 1
        shot "${2}_form_filled"
    fi
    adb shell input keyevent KEYCODE_BACK 2>/dev/null; settle 1
    dump; for b in "OK" "Create" "Make" "Done" "Save" "Add"; do tap_text "=$b" >/dev/null 2>&1 && { echo "confirmed with $b"; break; }; done
    settle 5; shot "${2}_made"; list "${2}_made" 50
}

make_board "Image board" image "" 150 500 500 900
make_board "Animation board" anim "" 560 500 900 900
make_board "Sprite board" sprite "2" 150 1000 510 1360
make_board "Tile board" tile "" 560 1000 900 1360

echo "== the Boards list"
tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3
tap_text "Boards" >/dev/null 2>&1; settle 3
shot boards_list; list boards_list 40
adb shell input keyevent KEYCODE_BACK; settle 2
shot final
adb logcat -d | grep -E "FATAL EXCEPTION" | head -5
echo "script done"
