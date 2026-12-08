# Rows 32 (image sequence import), 33 (sprite palette numbers) and 30 (rename asset), all through the system picker.
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
make_test_png /tmp/kb_f.png
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
for i in 001 002 003 004 005 006; do adb push /tmp/kb_f.png "/sdcard/Documents/JoyCreatorTest/shot_$i.png" >/dev/null; done
seed_projects
adb shell pm enable com.android.documentsui >/dev/null 2>&1
settle 10
grant_folder() {  # in the system folder picker: Documents > JoyCreatorTest > Allow
    settle 5; see picker_open
    # this emulator's picker shows only Downloads until internal storage is switched on
    tap_text "More options" >/dev/null 2>&1; settle 2
    tap_text "Show internal storage" >/dev/null 2>&1 || key 4; settle 3
    tap_text "Show roots" >/dev/null 2>&1; settle 2
    see picker_roots
    tap_text "Android SDK" >/dev/null 2>&1 || tap_text "sdk_gphone" >/dev/null 2>&1 || tap_text "Internal storage" >/dev/null 2>&1; settle 3
    see picker_storage
    tap_text "=Documents" >/dev/null 2>&1 || { swipe 540 1700 540 700 400; settle 2; tap_text "=Documents" >/dev/null 2>&1; }; settle 3
    tap_text "JoyCreatorTest" >/dev/null 2>&1; settle 3
    see picker_in_folder
    tap_text "ALLOW ACCESS TO" >/dev/null 2>&1 || tap_text "Allow access to" >/dev/null 2>&1; settle 3
    tap_text "=ALLOW" >/dev/null 2>&1 || tap_text "ALLOW" >/dev/null 2>&1; settle 7
}
open_import() {
    open_project kbd-b-main
    tool tool_sprites; settle 2
    tap 1035 2179; settle 4; see sheets_list
    tap_text "Image sequence from folder"
    grant_folder
}
# row 32
open_import
see row032_up_popup
typing row032_up; close_kbd
typing row032_up_lastbox -1; close_kbd
turned
see row032_side_popup
typing row032_side; close_kbd
rot 0
see row032_back_upright
# place it, then row 33: the dope sheet's number prompts
tap_text "=Import" >/dev/null 2>&1 || tap_text "Import" >/dev/null 2>&1; settle 6; see row033_placed
tool tool_sprites; settle 2; see row033_palette
tap_text "Dope sheet" || tap 950 2179; settle 4; see row033_dope
tap_text "Set ×N" || tap_text "Set"; settle 4; see row033_up_popup
typing row033_up; close_kbd
turned
see row033_side_popup
typing row033_side; close_kbd
rot 0
# row 30: asset browser
open_project kbd-b-main
tap_text "btn_asset_browser"
grant_folder
see row030_browser
finish_script
