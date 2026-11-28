# UI-TOPBAR: Studio's five top-bar controls: upright phone keeps the bar; every other case has them in the play row.
# A real project (the demo project: clips, layers), every sheet closed; upright, sideways, a long name, upright again.
. "$HERE_LIB/lib_app.sh"
through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2 3; do tap_text "Got it" >/dev/null 2>&1; key KEYCODE_BACK; settle 2; done      # close any sheet or hint over the picture
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0; settle 4
shot upright
adb shell settings put system user_rotation 1; settle 6
shot sideways
echo "== a long name"
tap_text "editor_title" >/dev/null 2>&1; settle 3; shot rename_open
adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 40); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text "My_very_long_project_name_test"; settle 1
key KEYCODE_BACK; settle 2      # hides the keyboard so the dialog button shows
tap_text "=Rename" >/dev/null 2>&1; settle 3
shot sideways_long_name
adb shell settings put system user_rotation 0; settle 6
shot upright_again
adb shell settings put system user_rotation 1
echo "script done"
