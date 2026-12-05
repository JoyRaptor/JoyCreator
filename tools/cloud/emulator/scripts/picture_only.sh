# STU-5 picture-only project: a blank audio project given one picture layer read 00:00 with no ruler (seen 12-04).
# The picture should now get black under it: the length reads the picture's length and the ruler shows. Undo the
# picture: the black goes with it and the project is empty again. Play: the picture shows over black.
. "$HERE_LIB/lib_app.sh"
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
shot picture_added
dump picture_added
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -E "[0-9]{2}:[0-9]{2}|[0-9]s\b" | head -20
adb logcat -d | grep -E "Auto-blank" | tail -5
tap_text "=Undo" || tap_text "Undo"
settle 3
shot picture_undone
dump picture_undone
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -E "[0-9]{2}:[0-9]{2}" | head -10
tap_text "=Redo" || tap_text "Redo"
settle 3
shot picture_redone
tap_text "=Play" || tap_text "Play"
settle 2
shot picture_playing
adb logcat -d | grep -E "Auto-blank|FATAL|AndroidRuntime" | tail -8
echo "script done"
