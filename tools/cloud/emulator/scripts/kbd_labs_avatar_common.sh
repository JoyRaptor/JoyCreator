# Avatar Studio rows 94-105. SIDE = up | side, PART = a | b | c | d. Sourced by kbd_labs_avatar_<part>_<side>.sh.
. "$HERE_LIB/scripts/kbd_labs_lib.sh"
through_intro; settle 3

turn() { [ "$SIDE" = side ] && { rot 0; rot 1; }; }
open_room() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/cc.joycreator.avatar.AvatarRoomActivity" >/dev/null
    settle 14
    turn
}
reach() {
    if [ "$SIDE" = side ]; then find_down "$1" 1800 900 500 "${2:-16}"; else find_down "$1" 540 2000 1550 "${2:-16}"; fi
}
# take the head part in hand (through the layer list), then show its card again
head_in_hand() {
    go "Every layer of the file" 4
    go "HEAD: take it in hand" 4
    go "Back to the card" 3
}
# confirm: close the keyboard if it is up and press the pop-up's OK
confirm() { close_kbd; go "=OK" 4; }

# row 97 (the name a part card asks for: a new shape) needs a part that takes shapes: the body
row97() {
    open_room
    go "=Set up" 4
    go "Every layer of the file" 4; go "Body: take it in hand" 4; go "Back to the card" 3
    shot body_card; list_ui body_card 60
    for i in $(seq 1 20); do
        has "A new pose of this part" && break
        has "Add pins around it" && go "Add pins around it" 4
        has "A new pose of this part" && break
        if [ "$SIDE" = side ]; then swipe 1800 900 1800 500 500; else swipe 540 2000 540 1550 500; fi
        settle 1
    done
    go "A new pose of this part" 4 && judge 97 "$SIDE" && leave
}

[ "$PART" = e ] && row97

if [ "$PART" = a ]; then
    open_room
    shot room; list_ui room 40
    go "Tap to rename this character" 4 && judge 94 "$SIDE" && leave

    open_room
    go "=Set up" 4; head_in_hand
    shot head_card; list_ui head_card 60
    tap_text "Go to “Colour sets”" >/dev/null 2>&1; settle 3
    reach "=Add by hand" && go "=Add by hand" 4 && judge 95 "$SIDE" && {
        confirm
        shot tone_made; list_ui tone_made 60
        reach "Give this colour set another name" && go "Give this colour set another name" 4 && judge 96 "$SIDE" && leave
    }

    row97

    open_room
    go "=Set up" 4; head_in_hand
    reach "Give this part another name" 24 && go "Give this part another name" 4 && judge 98 "$SIDE" && leave
fi

if [ "$PART" = b ]; then
    adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
    adb shell am force-stop "$PKG"; settle 2; launch_app; settle 10
    choose_folder || echo "choose_folder stopped early" | tee -a "$OUT/real.txt"

    open_room
    go "=Arrange" 4
    go "The stance" 3
    head_in_hand
    reach "Give this stance a new name" && go "Give this stance a new name" 4 && judge 99 "$SIDE" && leave

    open_room
    go "Export: keep it" 12
    shot export_sheet; list_ui export_sheet 60
    for i in 1 2 3 4 5 6; do
        kbd_up && break
        [ -n "$(box_point -1)" ] && break
        swipe $(($(screen_w) / 2)) $(($(screen_h) * 6 / 10)) $(($(screen_w) / 2)) $(($(screen_h) * 3 / 10)) 400; settle 2
    done
    shot export_name_row
    judge 103 "$SIDE" -1 && { settle 3; shot row103_later; leave; }

    # row 100 needs a character of one's own in the menu: rename Topps and keep it
    open_room
    go "Tap to rename this character" 4 && { box=$(box_point); adb shell input tap $box; settle 2; adb shell input text Two; settle 1; confirm; }
    settle 5
    go "Menu: your characters" 5
    tap_text "Save" >/dev/null 2>&1; settle 6
    if ! has "Create new scene"; then go "Menu: your characters" 5; fi
    shot menu; list_ui menu 50
    dump
    xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Two: open")
    [ -z "$xy" ] && xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Topps: open" 1)
    if [ -n "$xy" ]; then
        hold $xy 1200; settle 4
        shot card_menu
        go "=Rename" 4 && judge 100 "$SIDE" && leave
    else
        echo "100: no saved character card" | tee -a "$OUT/real.txt"
    fi
fi

if [ "$PART" = c ]; then
    open_room
    go "Menu: your characters" 5; go "Create new scene" 5; go "Start on the Meadow set" 9
    shot scene; list_ui scene 60
    go "=Set up" 4
    shot scene_setup; list_ui scene_setup 70
    reach "=Name it" && go "=Name it" 4 && judge 101 "$SIDE" && leave
    # row 102: one's own shots can be named on the empty stage (inside a scene they only offer Remove)
    open_room
    has "Leave" && go "=Leave" 4
    go "=Perform" 4
    shot empty_perform; list_ui empty_perform 40
    has "Keep the view the camera has now" || { go "The director" 4; go "=Shots" 5; }
    shot shots; list_ui shots 70
    go "Keep the view the camera has now" 5
    shot kept; list_ui kept 70
    dump
    xy=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
c = [n for n in ET.parse(sys.argv[1]).getroot().iter("node") if "Tap to go there" in n.get("content-desc", "")]
if c:
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", c[-1].get("bounds")))
    print((x0 + x1) // 2, (y0 + y1) // 2)
PY
)
    if [ -n "$xy" ]; then
        hold $xy 1200; settle 4
        shot shot_sheet; list_ui shot_sheet 30
        judge 102 "$SIDE" && leave
    else
        echo "102: no shot card" | tee -a "$OUT/real.txt"
    fi
fi

if [ "$PART" = d ]; then
    make_test_png /tmp/joy_test_pic.png
    adb push /tmp/joy_test_pic.png /sdcard/Download/joy_test_pic.png >/dev/null
    adb shell pm enable com.android.documentsui >/dev/null 2>&1
    open_room
    go "Menu: your characters" 5
    for i in 1 2 3 4; do has "Open the older Avatar Studio" && break; swipe $(($(screen_w) / 2)) $(($(screen_h) * 8 / 10)) $(($(screen_w) / 2)) $(($(screen_h) * 4 / 10)) 400; settle 2; done
    go "Open the older Avatar Studio" 8
    shot classic_chooser; list_ui classic_chooser 30
    go "New avatar from image" 6
    shot classic_picker; list_ui classic_picker 30
    if ! has "joy_test_pic"; then tap_text "Show roots" >/dev/null 2>&1; settle 2; tap_text "=Downloads" >/dev/null 2>&1; settle 3; fi
    go "joy_test_pic" 10
    turn
    shot classic_room; list_ui classic_room 60
    judge 104 "$SIDE" 0; close_kbd
    go "=+ Part" 4
    shot add_part; list_ui add_part 30
    dump
    xy=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.get("class", "").endswith("ListView") or n.get("class", "").endswith("RecyclerView"):
        for k in n:
            x0, y0, x1, y1 = map(int, re.findall(r"\d+", k.get("bounds")))
            print((x0 + x1) // 2, (y0 + y1) // 2)
            break
        break
PY
)
    [ -z "$xy" ] && xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=sheet")
    if [ -n "$xy" ]; then adb shell input tap $xy; settle 4; judge 105 "$SIDE" && leave; else echo "105: no sheet row" | tee -a "$OUT/real.txt"; fi
fi
finish
