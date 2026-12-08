# Rows 30 (rename asset) and 33 (sprite palette numbers).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
make_test_png /tmp/kb_f.png
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
for i in 001 002 003 004 005 006; do adb push /tmp/kb_f.png "/sdcard/Documents/JoyCreatorTest/shot_$i.png" >/dev/null; done
seed_projects
adb shell pm enable com.android.documentsui >/dev/null 2>&1
settle 10
grant_folder() {  # in the system folder picker: storage > Documents > JoyCreatorTest > Allow
    settle 5
    dump
    if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "shot_001" | grep -qv '^0$'; then
        tap_text "More options" >/dev/null 2>&1; settle 2
        tap_text "Show internal storage" >/dev/null 2>&1 || key 4; settle 3
        tap_text "Show roots" >/dev/null 2>&1; settle 2
        tap_text "Android SDK" >/dev/null 2>&1; settle 3
        tap_text "=Documents" >/dev/null 2>&1; settle 3
        tap_text "JoyCreatorTest" >/dev/null 2>&1; settle 3
    fi
    see picker_in_folder
    tap_text "ALLOW ACCESS TO" >/dev/null 2>&1 || tap_text "Allow access to" >/dev/null 2>&1; settle 3
    tap_text "=ALLOW" >/dev/null 2>&1 || tap_text "ALLOW" >/dev/null 2>&1; settle 7
}
# row 30: asset browser > tap an item's name
open_project kbd-b-main
tap_text "btn_asset_browser"
grant_folder
see row030_browser
tap_text "Rename " ; settle 4; see row030_up_popup
typing row030_up; close_kbd
turned
see row030_side_popup
typing row030_side; close_kbd
rot 0
# row 33: import the sequence, then dope sheet (the layers button, bottom right of the sprite drawer)
open_project kbd-b-main
tool tool_sprites; settle 2
tap 1035 2179; settle 4
tap_text "Image sequence from folder"
grant_folder
tap_text "=Import" >/dev/null 2>&1; settle 6
tap_text "Got it" >/dev/null 2>&1; settle 2
tap 950 2179; settle 4; see row033_dope
tap_text "Set ×N" || { swipe 900 2100 200 2100 400; settle 2; see row033_dope_scrolled; tap_text "Set ×N"; }
settle 4; see row033_up_popup
typing row033_up; close_kbd
turned
see row033_side_popup
typing row033_side; close_kbd
rot 0
finish_script
