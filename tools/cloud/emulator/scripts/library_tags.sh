# W1-P082 project tags, W1-P085 the supplies row, FILE-d sizes: with a real Joy Creator folder chosen, tag a Studio
# project from its Library sheet, filter the Library by the tag, read Tags.json on disk; then the Supplies chip's
# shelves with a pack's presets listed and the pack's size. Screen checks only: not the owner's look.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

# supplies to list: the person's own palette and paper, and an installed pack with a brush and a grade inside
adb shell mkdir -p "$F/Supplies/Palettes" "$F/Supplies/Papers" "'$F/Supplies/Packs/Film titles/Brushes'" "'$F/Supplies/Packs/Film titles/Looks'"
adb shell "echo '{\"name\":\"Dusk\",\"colors\":[\"#FF5500\",\"#2244AA\",\"#11CC88\",\"#F2D16B\"]}' > $F/Supplies/Palettes/Dusk.palette.json"
adb shell "echo '{\"name\":\"Cold press\",\"color\":\"#EDE3D0\"}' > $F/Supplies/Papers/Cold\ press.paper.json"
adb shell "echo '{\"id\":\"film-titles\",\"name\":\"Film titles\",\"version\":\"1.0\"}' > '$F/Supplies/Packs/Film titles/joypack.json'"
adb shell "echo '{\"name\":\"Ink\",\"size\":12}' > '$F/Supplies/Packs/Film titles/Brushes/Ink.brush.json'"
adb shell "echo '{\"name\":\"Teal orange\"}' > '$F/Supplies/Packs/Film titles/Looks/Teal orange.grade.json'"

# a project to tag
make_test_png /tmp/joy_test_pic.png; adb push /tmp/joy_test_pic.png /sdcard/Download/joy_test_pic.png >/dev/null
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 14
shot project_made
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 9
tap_text "Open the library" >/dev/null 2>&1; settle 6
tap_text "=Projects" >/dev/null 2>&1; settle 3; shot projects_no_tags_yet
# hold the first card itself: the text match centres on the whole grid row, which lands in the gap beside the card
swipe 277 410 277 410 1300; settle 4; shot sheet_with_tags_row
dump sheet; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
tap_text "Add tags" >/dev/null 2>&1; settle 3; shot tag_editor_empty
tap_text "New tag" >/dev/null 2>&1; settle 2
adb shell input text "holiday"; settle 1
tap_text "=Add" >/dev/null 2>&1; settle 4; shot tag_added_holiday
tap_text "New tag" >/dev/null 2>&1; settle 1
adb shell input text "kids"; settle 1
tap_text "=Add" >/dev/null 2>&1; settle 4; shot tag_added_kids
key 4; settle 2   # the keyboard down
tap_text "=kids" >/dev/null 2>&1; settle 4; shot tag_kids_taken_off
tap_text "=kids" >/dev/null 2>&1; settle 4; shot tag_kids_put_back
dump editor; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30
tap_text "=Done" >/dev/null 2>&1; settle 6; shot library_tag_row
dump tagrow; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "holiday|kids|tagged|All" | head -12
tap_text "=holiday" >/dev/null 2>&1; settle 3; shot library_filtered_holiday
echo "--- Tags.json on disk"
adb shell cat "$F/Tags.json"
echo "--- top of the folder"
adb shell ls -la "$F" | head -20

# the Supplies chip: shelves, pack presets "in Film titles", sizes in the list view
# the kind chips scroll to their end (with the tag row showing they sit at y 1806; choosing a kind clears the tag)
# The chip is the last in the kinds row: scroll the row until its centre is on screen (two fixed swipes fell short).
row_y=$(dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Projects" 0 | awk '{print $2; exit}')
[ -n "$row_y" ] || row_y=1806
for i in 1 2 3 4 5 6 7 8; do
    xy=$(dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Supplies and presets" 0 | head -1)
    x=${xy%% *}
    if [ -n "$x" ] && [ "$x" -gt 40 ] && [ "$x" -lt 1040 ]; then echo "Supplies chip on screen at $xy after $i look(s)"; break; fi
    swipe 1000 "$row_y" 200 "$row_y" 500; settle 2
done
tap_text "Supplies and presets" >/dev/null 2>&1; settle 4; shot supplies_shelves
dump supplies; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
tap_text "=Packs" >/dev/null 2>&1; settle 3; shot supplies_packs
tap_text "=Grades" >/dev/null 2>&1; settle 3; shot supplies_grades
swipe 277 410 277 410 1300; settle 4; shot sheet_pack_preset   # the only grade: the first card
key 4; settle 2
tap_text "library_view" >/dev/null 2>&1; settle 3   # the header's grid / list cycle (by its id)
tap_text "=All" >/dev/null 2>&1; settle 3; shot supplies_list_sizes
echo "script done"
