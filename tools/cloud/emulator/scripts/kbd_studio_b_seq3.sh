# Row 33: import a sequence, select it, open its dope sheet, use the number prompts (Set xN, Every Nth, Ramp).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
make_test_png /tmp/kb_f.png
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
for i in 001 002 003 004 005 006; do adb push /tmp/kb_f.png "/sdcard/Documents/JoyCreatorTest/shot_$i.png" >/dev/null; done
seed_projects
adb shell pm enable com.android.documentsui >/dev/null 2>&1
settle 10
open_project kbd-b-main
tool tool_sprites; settle 2
tap 1035 2179; settle 4
tap_text "Image sequence from folder"; settle 5
tap_text "More options" >/dev/null 2>&1; settle 2
tap_text "Show internal storage" >/dev/null 2>&1 || key 4; settle 3
tap_text "Show roots" >/dev/null 2>&1; settle 2
tap_text "Android SDK" >/dev/null 2>&1; settle 3
tap_text "=Documents" >/dev/null 2>&1; settle 3
tap_text "JoyCreatorTest" >/dev/null 2>&1; settle 3
tap_text "ALLOW ACCESS TO" >/dev/null 2>&1; settle 3
tap_text "=ALLOW" >/dev/null 2>&1; settle 7
tap_text "=Import" >/dev/null 2>&1; settle 7
tap_text "Got it" >/dev/null 2>&1; settle 2
see after_import
# the sprite drawer: pick the new sequence (its chip, or its bar on the timeline), then the dope sheet button
dump
if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "shot" | grep -qv '^0$'; then
    tap_text "=Close" >/dev/null 2>&1; settle 2
    tap 600 1762; settle 3
    see lane_tapped
    tool tool_sprites; settle 2
    tap_text "Got it" >/dev/null 2>&1; settle 2
fi
see palette
tap_text "shot" >/dev/null 2>&1; settle 3
see picked
tap 950 2179; settle 4; see dope
# more rows, so the whole tool row is on screen
dump
hy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Drag up for more rows" | awk '{print $2}')
swipe 540 "${hy:-1892}" 540 $(( ${hy:-1892} - 500 )) 600; settle 3
see dope_tall
prompt() {  # <chip> <tag>
    local i
    for i in 1 2 3; do
        dump
        xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" | head -1)
        case "$xy" in ""|"0 0") ;; *) break ;; esac
        y=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "On ones" | awk '{print $2}')
        swipe 900 "${y:-2050}" 200 "${y:-2050}" 400; settle 2
    done
    echo "chip $1 at: $xy"
    [ -n "$xy" ] && adb shell input tap $xy
    settle 4; see "$2_popup"
    typing "$2"
    close_kbd
}
prompt "Set ×N" row033_up
key 4; settle 2
see after_first
turned
see side_open
prompt "Set ×N" row033_side
finish_script
