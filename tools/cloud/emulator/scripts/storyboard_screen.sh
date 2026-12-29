# FLD-d Story Board screen (owner's picks L1, pinboard default, top bar Search / Send to Studio / Joybot):
# two TEST pictures pinned from the Library (debug Library door), the board opens with both in story order, a drag
# moves card 2 to place 1 (one change, saved), Undo puts it back, a card note and a tag are saved and the tag's chip
# shows, the Library's Story Boards button opens the board, Send to Studio opens Studio with the files and the note
# as a mark. Logs: tag StoryBoard ("shown N boards; <name>, M cards", "send F files, K marks").
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Let me in" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
adb shell "rm -f $F/.joycreator/boards/*"   # none left by a walk before this one on the same emulator
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
dump_has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv "^0$"; }
board_json() { B=$(adb shell ls "$F/.joycreator/boards" | tr -d '\r' | grep 'board.json' | head -1); adb shell cat "$F/.joycreator/boards/$B" | tr -d '\r'; }
resumed() { adb shell dumpsys activity activities | grep -m1 mResumedActivity; }

make_test_png /tmp/sb.png
adb push /tmp/sb.png "$F/Sbone.png" >/dev/null
adb push /tmp/sb.png "$F/Sbtwo.png" >/dev/null
adb shell am force-stop "$PKG"; settle 3

# pin both through the Library sheet (the door logs where the sheet's rows are)
for n in Sbone Sbtwo; do
    adb logcat -c
    adb shell am start -n "$DOOR" -e room library --ez all true -e q "$n" --ez sheet true >/dev/null
    XY=""
    for i in $(seq 1 20); do
        XY=$(adb logcat -d -s LibraryDoor:I | grep -o "row Pin to Story Board at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //')
        [ -n "$XY" ] && break; settle 2
    done
    if [ -n "$XY" ]; then adb shell input tap ${XY%,*} ${XY#*,}; echo "pinned $n at $XY"; else echo "no pin row for $n"; fi
    settle 4; key 4; settle 2
done
J=$(board_json); echo "$J"
if echo "$J" | grep -q 'Sbone.png' && echo "$J" | grep -q 'Sbtwo.png'; then echo "CHECK both pictures pinned: PASS"; else echo "CHECK both pictures pinned: FAIL"; fi

# the board screen
adb logcat -c
adb shell am start -n "$DOOR" -e room storyboard >/dev/null; settle 8
adb logcat -d -s StoryBoard:I | tail -3
if adb logcat -d -s StoryBoard:I | grep -q "2 cards"; then echo "CHECK board opens with its 2 cards: PASS"; else echo "CHECK board opens with its 2 cards: FAIL"; fi
if resumed | grep -q StoryBoardActivity; then echo "CHECK Story Board screen in front: PASS"; else echo "CHECK Story Board screen in front: FAIL"; resumed; fi
shot board_pinboard
dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
if dump_has "1. Sbone" && dump_has "2. Sbtwo"; then echo "CHECK cards numbered in story order: PASS"; else echo "CHECK cards numbered in story order: FAIL"; fi
for d in "Search this board" "Send to Studio" "Joybot"; do
    if dump_has "$d"; then echo "CHECK top bar has $d: PASS"; else echo "CHECK top bar has $d: FAIL"; fi
done
if dump_has "more_vert"; then echo "CHECK no ⋮ in the top bar: FAIL"; else echo "CHECK no ⋮ in the top bar: PASS"; fi
if dump_has "STORY ORDER"; then echo "CHECK story strip shows: PASS"; else echo "CHECK story strip shows: FAIL"; fi

bar_clear() {   # in the last dump: the bar with "=Undo" is our own banner, and it ends above the strip of the story order
    python3 - "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[1])
import uia
ns = uia.nodes("/tmp/ui.xml")
undo = uia.match(ns, "=Undo"); strip = uia.match(ns, "STORY ORDER")
ours = any(n["rid"].endswith("dialogkit_banner") for n in ns); stock = any("snackbar" in n["rid"] for n in ns)
print("INFO Undo", [n["b"] for n in undo], "strip", [n["b"] for n in strip], "ours", ours, "stock", stock)
ok = undo and strip and ours and not stock and undo[0]["b"][3] < strip[0]["b"][1]
print("CHECK the bar with Undo is our banner, clear of the strip: " + ("PASS" if ok else "FAIL"))
PY
}
# drag card 2 onto card 1: one change, saved; Undo puts it back
P1=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "1. Sbone"); P2=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "2. Sbtwo")
echo "card 1 at $P1, card 2 at $P2"
if [ -n "$P1" ] && [ -n "$P2" ]; then
    set -- $P2; X2=$1; Y2=$2; set -- $P1; X1=$1; Y1=$2
    X1=20   # past card 1: a swap needs the dragged card's edge beyond the other card's edge, not just its middle
    adb shell input motionevent DOWN $X2 $Y2 2>&1 | head -3; sleep 1.2
    for k in 1 2 3 4 5 6; do adb shell input motionevent MOVE $(( X2 + (X1 - X2) * k / 6 )) $(( Y2 + (Y1 - Y2) * k / 6 )) 2>&1 | head -1; sleep 0.15; done
    sleep 0.4; adb shell input motionevent UP $X1 $Y1 2>&1 | head -1
    settle 2
    if ! board_json | grep -o '"rel":"[^"]*"' | head -1 | grep -q Sbtwo; then
        echo "motionevent did not move it; trying draganddrop"
        adb shell input draganddrop $X2 $Y2 $X1 $Y1 2500 2>&1 | head -4; settle 3
    fi
fi
shot after_drag
adb logcat -d -s StoryBoard:I | grep -E "drag|drop|hold" | tail -8
J=$(board_json)
FIRST=$(echo "$J" | grep -o '"rel":"[^"]*"' | head -1)
echo "first after drag: $FIRST"
if [ "$FIRST" = '"rel":"Sbtwo.png"' ]; then echo "CHECK drag moves card 2 to place 1 (saved): PASS"; else echo "CHECK drag moves card 2 to place 1 (saved): FAIL"; fi
tap_text "=Undo" >/dev/null 2>&1; bar_clear; settle 1; shot after_undo; settle 3
FIRST=$(board_json | grep -o '"rel":"[^"]*"' | head -1)
if [ "$FIRST" = '"rel":"Sbone.png"' ]; then echo "CHECK Undo puts it back (one step): PASS"; else echo "CHECK Undo puts it back (one step): FAIL ($FIRST)"; fi

# the largest letters: the longest sentence the bar says, and its Undo still whole, on the screen and open to a screen reader
adb shell settings put system font_scale 2.0; settle 7
tap_text "1. Sbone" >/dev/null 2>&1; settle 3
adb shell input swipe 540 1700 540 700 700; settle 1
tap_text "Take off the board" >/dev/null 2>&1; settle 1; shot banner_largest_letters; dump; bar_clear
python3 - <<'PY'
import re, xml.etree.ElementTree as ET
u = [n for n in ET.parse("/tmp/ui.xml").getroot().iter("node") if n.get("text") == "Undo"]
b = [int(x) for x in re.findall(r"\d+", u[0].get("bounds"))] if u else [0, 0, 0, 0]
print("INFO largest letters: Undo at", b, "focusable", u and u[0].get("focusable"))
ok = u and b[2] - b[0] > 100 and b[3] - b[1] > 80 and b[2] <= 1080 and u[0].get("focusable") == "true" and u[0].get("clickable") == "true"
print("CHECK largest letters: Undo is whole and a screen reader can reach it: " + ("PASS" if ok else "FAIL"))
PY
tap_text "=Undo" >/dev/null 2>&1; settle 3
if board_json | grep -q "Sbone"; then echo "CHECK largest letters: Undo brings the card back: PASS"; else echo "CHECK largest letters: Undo brings the card back: FAIL"; fi
adb shell settings put system font_scale 1.0; settle 7

# a card's sheet: a note and a tag
tap_text "1. Sbone" >/dev/null 2>&1; settle 3; shot card_sheet
tap_text "Add a note to this card" >/dev/null 2>&1; settle 5
adb shell input text "Gate"; settle 4
tap_text "=Done" >/dev/null 2>&1; settle 4
shot after_note; board_json
if board_json | grep -q '"note":"Gate"'; then echo "CHECK card note saved: PASS"; else echo "CHECK card note saved: FAIL"; fi
tap_text "1. Sbone" >/dev/null 2>&1; settle 3
tap_text "=Add a tag" >/dev/null 2>&1; settle 5
adb shell input text "opening"; settle 3
tap_text "=Done" >/dev/null 2>&1; settle 4
if board_json | grep -q '"tags":\["opening"\]'; then echo "CHECK tag saved: PASS"; else echo "CHECK tag saved: FAIL"; fi
if dump_has "#opening"; then echo "CHECK tag chip shows: PASS"; else echo "CHECK tag chip shows: FAIL"; fi
shot board_tagged

# search narrows the board
tap_text "Search this board" >/dev/null 2>&1; settle 2
adb shell input text "Sbtwo"; settle 3
if dump_has "2. Sbtwo" && ! dump_has "1. Sbone"; then echo "CHECK search narrows to the match: PASS"; else echo "CHECK search narrows to the match: FAIL"; fi
shot board_search
key 4; settle 2

# the Library's door
adb shell am start -n "$DOOR" -e room library >/dev/null; settle 8
tap_text "Story Boards" >/dev/null 2>&1; settle 5
if resumed | grep -q StoryBoardActivity; then echo "CHECK Library's Story Boards button opens the board: PASS"; else echo "CHECK Library's Story Boards button opens the board: FAIL"; resumed; fi

# Send to Studio: a new project with both files, the note as a mark
adb logcat -c
tap_text "Send to Studio" >/dev/null 2>&1; settle 12
adb logcat -d -s StoryBoard:I | tail -2
if adb logcat -d -s StoryBoard:I | grep -q "send 2 files, 1 marks"; then echo "CHECK Send hands 2 files and 1 mark to Studio: PASS"; else echo "CHECK Send hands 2 files and 1 mark to Studio: FAIL"; fi
if resumed | grep -q FaditorEditorActivity; then echo "CHECK Studio opens: PASS"; else echo "CHECK Studio opens: FAIL"; resumed; fi
shot studio_from_board
if dump_has "1 mark"; then echo "CHECK the note shows as a mark in Studio: PASS"; else echo "CHECK the note shows as a mark in Studio: LOOK (studio_from_board.png)"; fi
echo "script done"
