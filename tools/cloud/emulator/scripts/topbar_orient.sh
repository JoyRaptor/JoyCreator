# UI-TOPBAR: Studio's five top-bar controls: upright phone keeps the bar; every other case has them in the play row.
# Opens a blank Studio project, then shoots upright, sideways, upright again and sideways again (moves live, nothing lost).
. "$HERE_LIB/lib_app.sh"
through_intro
settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Blank audio project" >/dev/null 2>&1; settle 16
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0; settle 4
shot upright
dump upright; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "back\|asset\|joybot\|export\|title\|project" | head -12
adb shell settings put system user_rotation 1; settle 6
shot sideways
dump sideways; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "back\|asset\|joybot\|export\|title\|project" | head -12
adb shell settings put system user_rotation 0; settle 6
shot upright_again
adb shell settings put system user_rotation 1; settle 6
shot sideways_again
adb shell settings put system user_rotation 0
adb shell wm size; adb shell dumpsys window displays | grep -m2 -i "smallestScreenWidth\|mCurrentRotation"
echo "script done"
