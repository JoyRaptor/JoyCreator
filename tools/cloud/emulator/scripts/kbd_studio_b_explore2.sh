# Look at the doors that need the tool bar, the timeline and the system folder picker.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
adb shell pm enable com.android.documentsui >/dev/null 2>&1
open_project kbd-b-main
hold 700 1975; settle 4; see audio_hold
open_project kbd-b-main
tool tool_transcript; see transcript
open_project kbd-b-main
tool tool_move; see move
open_project kbd-b-main
tool tool_sprites; see sprites
open_project kbd-b-main
tap 540 1505; settle 3; see ruler_tap
tap_text "1 mark" && settle 3; see marks_list
open_project kbd-b-slide
settle 15
dtap 540 700; settle 5; see slide_dtap
finish_script
