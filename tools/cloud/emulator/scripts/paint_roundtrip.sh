# DOOR-4: Studio -> JoyBrush -> Studio. Add, Add image, "Paint on this frame in JoyBrush"; JoyBrush opens the frame as a
# drawing; Joybot, Files, Export, Whole drawing, "Back to Studio" puts it back into the same project as a new layer; one
# Back then leaves Studio (no second editor left underneath). On a build without DOOR-4 it stops at the sheet (BEFORE).
. "$HERE_LIB/lib_app.sh"
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
echo "== 1. the Add image sheet"
# the seeded picture is selected, and a selection swaps the Add button for its own tools: let go of it first
for spot in "540 1500" "300 1990" "540 140"; do
    dump add_find; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=Add" | grep -qv '^0$' && break
    tap $spot; settle 2
done
tap_text "=Add" >/dev/null 2>&1 || { shot no_add_button; list no_add_button 60; }
settle 3
tap_text "Add image" >/dev/null 2>&1; settle 3
shot add_image_sheet; list add_image_sheet 25
tap_text "Paint on this frame" >/dev/null 2>&1 || { echo "no Paint on this frame row (expected on a build without DOOR-4)"; echo "script done"; exit 0; }
echo "== 2. JoyBrush opens on the frame"
settle 5; shot getting_frame
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "JoyBrushActivity" && break
    settle 5
done
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
settle 3; shot joybrush_frame_note
settle 8; shot joybrush_frame; list joybrush_frame 40
echo "== 3. a mark on the top layer"
adb shell input swipe 300 900 800 1300 600; settle 2
adb shell input swipe 300 1300 800 900 600; settle 3
shot joybrush_painted
echo "== 4. Back to Studio"
tap_text "Joybot" >/dev/null 2>&1 || tap 1020 105; settle 3
shot joybot_menu; list joybot_menu 40
tap_text "=Files" >/dev/null 2>&1 || tap_text "Files" >/dev/null 2>&1; settle 3
tap_text "Export…" >/dev/null 2>&1 || tap_text "Export" >/dev/null 2>&1; settle 3
shot export_menu; list export_menu 30
tap_text "Whole drawing" >/dev/null 2>&1; settle 3
shot export_whole; list export_whole 30
tap_text "Back to Studio" >/dev/null 2>&1 || { shot no_back_to_studio; echo "no Back to Studio row"; }
settle 6; shot carrying
for i in 1 2 3 4 5 6 7 8; do
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "FaditorEditorActivity" && break
    settle 4
done
settle 6; shot back_in_studio; list back_in_studio 50
echo "== activities after the way back (one editor, no JoyBrush underneath)"
adb shell dumpsys activity activities | grep -E "Hist #|\* ActivityRecord" | grep -E "fadcam|joycreator" | head -12
echo "== 5. one Back leaves Studio"
key KEYCODE_BACK; settle 4; shot after_one_back
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
echo "script done"
