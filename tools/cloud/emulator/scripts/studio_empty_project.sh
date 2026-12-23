# An empty Studio project offers a way in: an Add button in the picture, the starting tools first, Export says why it can't.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-empty '{}'
proj TEST-film '{"clips":[c("wide",4000)]}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
open_studio TEST-empty; see empty_open; calm "empty: opening"
has "Add a video, picture or sound" && r=1 || r=0; yes_no "the empty project shows the Add button" $r
tap_text btn_export >/dev/null 2>&1; settle 2; see empty_export
has "Export now" && r=0 || r=1; yes_no "Export does not open for nothing" $r
settle 4
tap_text "Add a video, picture or sound" >/dev/null 2>&1; settle 3; see empty_add_sheet
has "Music or sound" && r=1 || r=0; yes_no "the button opens the Add sheet" $r
adb shell input keyevent 4; settle 2
tap_text tool_text >/dev/null 2>&1; settle 4; see empty_text_added; calm "empty: a title added"
has "Add a video, picture or sound" && r=0 || r=1; yes_no "the button goes once a title is in" $r
adb shell input keyevent 4; settle 2; tap_text btn_undo >/dev/null 2>&1; settle 3; see empty_text_undone; calm "empty: undone"
open_studio TEST-film; see film_open; calm "film: opening"
has "Add a video, picture or sound" && r=0 || r=1; yes_no "a project with a film has no such button" $r
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
