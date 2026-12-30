# limit: 2000
# The Story Board used hard (bug hunt 12-25): boards with the same card numbers, 300 cards, long and right-to-left names,
# a long note and many tags, fast double taps, a turned screen, a drop with something else pressed at once, files that go or
# change behind the app's back, a change made while the boards are being read, a full phone, the folder away, a save cut off.
# Boards are written straight into the throwaway emulator's folder. Each line "CHECK ...: PASS|FAIL"; INFO lines are numbers.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
B="$F/.joycreator/boards"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
verdict() { if [ "$2" = yes ]; then echo "CHECK $1: PASS"; else echo "CHECK $1: FAIL ${3:-}"; fi; }
yes_if() { "$@" >/dev/null 2>&1 && echo yes; }
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }      # in the last dump
hasnt() { ! has "$1"; }
resumed() { adb shell dumpsys activity activities | grep -m1 mResumedActivity; }
crashes() { adb logcat -d -b crash | grep -c "Process: $PKG"; }
stands() {   # stands <what>: no crash since the last look
    local n; n=$(crashes)
    verdict "$1: the app stands" "$([ "$n" = 0 ] && echo yes)" "($n crashes)"
    [ "$n" = 0 ] || { adb logcat -d -b crash | grep -v '^$' | tail -40 >> "$OUT/crashes.txt"; adb logcat -d -b crash | grep -m3 -E "FATAL|Exception|at com.fadcam"; adb logcat -b crash -c; }
}
fdump() {   # a dump that writes nothing on the phone (for a full one)
    adb exec-out uiautomator dump /dev/tty 2>/dev/null | python3 -c '
import sys
b = sys.stdin.buffer.read(); a = b.find(b"<?xml"); z = b.find(b"</hierarchy>")
open("/tmp/ui.xml", "wb").write(b[a:z + 12] if a >= 0 and z > 0 else b"")'
}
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
at() { python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" "${2:-0}"; }                 # "x y" in the last dump
card_json() { adb shell cat "$B/$1.board.json" | tr -d '\r'; }
wait_shown() { local i; for i in $(seq 1 60); do adb logcat -d -s StoryBoard:I | grep -q "shown " && return 0; sleep 1; done; echo "never shown"; return 1; }
open_board() {   # open_board <id>: a fresh app on that board
    adb shell am force-stop "$PKG"
    printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <string name="last_board">%s</string>\n</map>\n' "$1" > /tmp/sb.xml
    adb push /tmp/sb.xml "/data/data/$PKG/shared_prefs/story_board.xml" >/dev/null
    adb shell chown "$APPUID:$APPUID" "/data/data/$PKG/shared_prefs/story_board.xml"
    adb shell chmod 660 "/data/data/$PKG/shared_prefs/story_board.xml"
    adb logcat -c
    T0=$(adb shell date +%s.%N | tr -d '\r')
    adb shell am start -n "$DOOR" -e room storyboard >/dev/null
    wait_shown; settle 3
}
only() { adb shell "rm -f $B/*"; adb push "/tmp/sbh/boards/$1.board.json" "$B/" >/dev/null; }
away_and_back() { adb shell am start -a android.settings.SETTINGS >/dev/null; settle 3; "$@"; adb logcat -c; key 4; }

adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Let me in" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || { echo "CHECK a folder is chosen: FAIL"; exit 1; }
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
adb shell am force-stop "$PKG"
adb logcat -G 8M; adb logcat -b crash -c

# ── the pictures and the boards ─────────────────────────────────────────────────────────────────────────────────────────
mkdir -p /tmp/sbh/pics/Many /tmp/sbh/boards
python3 - <<'PY'
import colorsys, hashlib, json, struct, zlib
def png(path, rgb, w=480, h=360):
    raw = (b"\0" + bytes(rgb) * w) * h
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    b = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
    open("/tmp/sbh/pics/" + path, "wb").write(b)
    return "v1:%d:%s" % (len(b), hashlib.sha256(b).hexdigest()[:24])
def f(n, rel, fp, **k): return dict(id="c%d" % n, kind="file", rel=rel, fingerprint=fp, **k)
def note(n, words, **k): return dict(id="c%d" % n, kind="note", note=words, **k)
def board(i, name, created, cards):
    json.dump(dict(format="joy-storyboard", version=1, id=i, name=name, created=created, next=len(cards) + 1, cards=cards),
              open("/tmp/sbh/boards/%s.board.json" % i, "w", encoding="utf-8"), ensure_ascii=False)
red, green = png("Red.png", (200, 40, 40)), png("Green.png", (40, 160, 60))
blue, yellow = png("Blue.png", (40, 70, 200)), png("Yellow.png", (220, 200, 40))
board("alpha", "Alpha", 1000, [f(1, "Red.png", red), note(2, "Alpha note"), f(3, "Green.png", green, note="Old words", tags=["opening"])])
board("beta", "Beta", 2000, [f(1, "Blue.png", blue), f(2, "Yellow.png", yellow), f(3, "Blue.png", blue)])
many = []
for i in range(1, 301):
    r, g, b = colorsys.hsv_to_rgb(i / 300, .7, .8)
    many.append(f(i, "Many/tile %d.png" % i, png("Many/tile %d.png" % i, (int(r * 255), int(g * 255), int(b * 255), )), tags=["row %d" % (i % 7)]))
board("many", "Three hundred", 3000, many)
arabic, long1 = "تسجيل العيد في بيت الجدة مع كل الأطفال", "Donaudampfschifffahrtsgesellschaftskapitaensmuetzenabzeichenverleihungsurkundenausgabestelle"
fa, fl = png(arabic + ".png", (150, 60, 160)), png(long1 + ".png", (60, 150, 160))
board("names", "The very long name of a board about Donaudampfschifffahrtsgesellschaft", 4000, [
    f(1, arabic + ".png", fa, tags=["عائلة"]), f(2, long1 + ".png", fl, tags=["w" * 40, "two"]),
    note(3, "הערה ארוכה על המוזיקה שנכנסת כאן, ואז שקט"), note(4, long1 + long1), f(5, "Red.png", red, tags=["opening"]), note(6, "")])
board("busy", "Busy", 5000, [f(1, "Red.png", red, note="A long thought about this picture. " * 110, tags=["tag number %d" % i for i in range(1, 16)]),
                             f(2, "Green.png", green)])
board("five", "Five", 6000, [f(1, "Red.png", red), f(2, "Green.png", green), f(3, "Blue.png", blue), f(4, "Yellow.png", yellow), note(5, "The end")])
PY
adb push /tmp/sbh/pics/. "$F/" >/dev/null
adb shell mkdir -p "$B"
echo "INFO pictures on the phone: $(adb shell ls "$F/Many" | wc -l)"

# ── 1. two boards, whose cards carry the same numbers inside ────────────────────────────────────────────────────────────
echo "--- 1 two boards"
only alpha; adb push /tmp/sbh/boards/beta.board.json "$B/" >/dev/null
open_board alpha; dump two; shot two_boards_alpha
verdict "with two boards, each card shows its own file" "$(has "1. Red" && has "3. Green" && echo yes)" "($(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "1. " | head -1))"
verdict "a note stays a note" "$(yes_if has "2. Note: Alpha note")"

# ── 2. 300 cards ────────────────────────────────────────────────────────────────────────────────────────────────────────
echo "--- 2 three hundred cards"
only many; open_board many
T1=$(adb logcat -d -v epoch -s StoryBoard:I | grep -m1 "shown " | awk '{print $1}')
TOOK=$(python3 -c "print('%.1f' % (float('${T1:-0}') - float('$T0')))"); echo "INFO 300 cards on screen after $TOOK s"
verdict "300 cards are there within 10 s of a cold start" "$(python3 -c "print('yes' if 0 < $TOOK < 10 else '')")" "($TOOK s)"
settle 6
adb shell dumpsys meminfo "$PKG" > "$OUT/meminfo_300.txt"
VIEWS=$(grep -o " Views: *[0-9]*" "$OUT/meminfo_300.txt" | head -1 | grep -o "[0-9]*"); echo "INFO 300 cards: $VIEWS views, $(grep -m1 "TOTAL" "$OUT/meminfo_300.txt")"
verdict "300 cards do not build 300 cards' worth of views" "$([ "${VIEWS:-9999}" -lt 700 ] && echo yes)" "($VIEWS views)"
shot many_top
adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
dump; tap_text "Search this board" >/dev/null 2>&1; settle 2; adb shell input text "tile"; settle 3
adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames|Janky|th percentile" | sed 's/^/INFO typing: /'
adb shell input text "%s29"; settle 3; dump; shot many_search
verdict "search among 300 finds its cards" "$(has "29. tile 29" && has "290. tile 290" && hasnt "30. tile 30" && echo yes)"
key 4; settle 1; dump; tap_text "Search this board" >/dev/null 2>&1; settle 2
# a slow emulator can take a swipe for a tap, which opens a card: then back to the board, and on
for r in $(seq 1 30); do
    for k in 1 2 3 4 5; do swipe 362 1500 362 500 250; done; settle 1; dump
    has "300. tile 300" && break
    if has ".png" || has "Take off the board"; then key 4; settle 1; fi
done
settle 2; shot many_end; dump many_end
verdict "the last of 300 is reached" "$(yes_if has "300. tile 300")"
stands "300 cards"

# ── 3. names ────────────────────────────────────────────────────────────────────────────────────────────────────────────
echo "--- 3 names, large text"
only names; open_board names; shot names; dump names
for s in 1.3 2.0; do adb shell settings put system font_scale $s; settle 6; shot "names_text_$s"; done
adb shell settings put system font_scale 1.0; settle 5
stands "long and right-to-left names, large text"

# ── 4. a long note and many tags on one card ────────────────────────────────────────────────────────────────────────────
echo "--- 4 a busy card"
only busy; open_board busy; dump; tap_text "1. " >/dev/null 2>&1; settle 3; shot busy_sheet
for k in 1 2 3 4 5 6; do swipe 540 1700 540 500 700; settle 1; done
dump busy; shot busy_sheet_end
set -- $(at "Take off the board"); Y=${2:-9999}
verdict "Take off the board can be reached under a long note and 15 tags" "$([ "$Y" -lt 2150 ] && echo yes)" "(at y $Y)"
key 4; settle 2

# ── 5. a card's note: cleared; left as it was ───────────────────────────────────────────────────────────────────────────
echo "--- 5 notes"
only alpha; open_board alpha
dump; tap_text "3. " >/dev/null 2>&1; settle 3; tap_text "Edit this card" >/dev/null 2>&1; settle 4
tap_text "=Done" >/dev/null 2>&1; settle 2; dump; shot note_unchanged
verdict "a note left as it was is no change to undo" "$(hasnt "Note saved" && hasnt "=Undo" && echo yes)"
settle 8
dump; tap_text "3. " >/dev/null 2>&1; settle 3; tap_text "Edit this card" >/dev/null 2>&1; settle 4
adb shell input keyevent 123 67 67 67 67 67 67 67 67 67 67 67 67; settle 2; shot note_emptied
tap_text "=Done" >/dev/null 2>&1; settle 4
verdict "a card's note can be cleared" "$(card_json alpha | grep -q "Old words" || echo yes)"
stands "notes"

# ── 6. fast double taps ─────────────────────────────────────────────────────────────────────────────────────────────────
echo "--- 6 double taps"
only five; open_board five; dump; set -- $(at "1. ")
adb shell "input tap $1 $2 & input tap $1 $2 & wait"; settle 4; key 4; settle 3; dump; shot card_tapped_twice
verdict "a card tapped twice opens one sheet" "$(yes_if hasnt "Take off the board")"
for k in 1 2; do has "Take off the board" && { key 4; settle 2; dump; }; done
set -- $(at "Send to Studio"); adb logcat -c
adb shell "input tap $1 $2 & input tap $1 $2 & input tap $1 $2 & wait"; settle 16
N=$(adb shell dumpsys activity activities | grep -c "Hist #.*FaditorEditorActivity"); shot sent_twice
verdict "Send tapped three times makes one project" "$([ "$N" = 1 ] && echo yes)" "($N Studios, $(adb logcat -d -s StoryBoard:I | grep -c "send ") sends)"
for k in 1 2 3 4 5 6; do resumed | grep -q StoryBoardActivity && break; key 4; settle 4; done
settle 3; dump; shot back_from_studio
verdict "back from Studio the board is as it was" "$(has "1. Red" && has "4. Yellow" && echo yes)"
stands "double taps and Studio"

# ── 7. turned, and a short window ───────────────────────────────────────────────────────────────────────────────────────
echo "--- 7 turning"
widest() { python3 - <<'PY'
import re, sys
sys.path.insert(0, "tools/cloud/emulator")
import uia
w = [n["b"][2] - n["b"][0] for n in uia.nodes("/tmp/ui.xml") if re.match(r"\d+\. ", n["desc"])]
print(max(w) if w else 0)
PY
}
adb shell settings put system accelerometer_rotation 0
only five; open_board five; dump; W0=$(widest)
tap_text "2. " >/dev/null 2>&1; settle 3
adb shell settings put system user_rotation 1; settle 5; shot turned_with_sheet; dump
for k in 1 2 3; do swipe 1050 1010 1050 250 700; settle 1; done;   # from the sheet's own title: above it closes it
 shot turned_sheet_end; dump; set -- $(at "Take off the board")
verdict "turned with a card's sheet open: its last row can be reached" "$([ "${2:-9999}" -lt 1070 ] && echo yes)" "(at y ${2:-none})"
has "Take off the board" && { key 4; settle 3; }   # only when the sheet is still there: Back would leave the board
dump; shot turned; W1=$(widest)
echo "INFO widest card: $W0 upright, $W1 after turning sideways"
verdict "turned sideways, the cards keep a card's size" "$([ "$W1" -gt 0 ] && [ "$W1" -lt 520 ] && echo yes)" "($W1 px, upright $W0)"
open_board five; adb shell settings put system user_rotation 0; settle 5; dump; shot turned_upright; W2=$(widest)
verdict "opened sideways and turned upright, the cards keep a card's size" "$([ "$W2" -gt 260 ] && echo yes)" "($W2 px)"
adb shell wm size 1080x1000; settle 5; shot half_height; dump; tap_text "1. " >/dev/null 2>&1; settle 3; shot half_height_sheet
key 4; settle 2; adb shell wm size 1080x2220; settle 5; dump; shot whole_again
verdict "a half-height window and back: all cards are there" "$(has "1. Red" && has "4. Yellow" && echo yes)"
stands "turning"

# ── 8. dropped, and something else pressed before the card has settled (slow animations make the moment long) ───────────
echo "--- 8 a drop and a press"
only five; open_board five
adb shell settings put global animator_duration_scale 10; settle 2; dump
set -- $(at "=All"); CX=$1; CY=$2; set -- $(at "1. "); X1=20; Y1=$2; set -- $(at "2. ")
adb shell "input draganddrop $1 $2 $X1 $Y1 2500; input tap $CX $CY"; settle 6; shot drop_and_press
adb logcat -d -s StoryBoard:I | grep -E "drag|drop" | tail -4
stands "a chip pressed as a dropped card settles"
FIRST=$(card_json five | grep -o '"rel":"[^"]*"' | head -1)
verdict "and the card is where it was dropped" "$([ "$FIRST" = '"rel":"Green.png"' ] && echo yes)" "($FIRST)"
adb shell settings put global animator_duration_scale 0

# ── 9. files that go, change or are renamed while the board is away ─────────────────────────────────────────────────────
echo "--- 9 behind the app's back"
only five; open_board five; tap_text "Not now" >/dev/null 2>&1; settle 2   # the crash question, when part 8 crashed
outside() { adb shell "rm $F/Green.png; mv $F/Blue.png '$F/Sea.png'; cp $F/Yellow.png /sdcard/Download/keep.png; cat $F/Red.png >> $F/Yellow.png"; }
away_and_back outside; wait_shown; settle 3; dump; shot outside_changes
verdict "a deleted picture shows as missing" "$(yes_if has "2. Green, MISSING")"
verdict "a picture that was changed is still there" "$(has "4. Yellow" && hasnt "4. Yellow, MISSING" && echo yes)"
adb shell "cp /sdcard/Download/keep.png $F/Yellow.png; rm /sdcard/Download/keep.png; mv '$F/Sea.png' $F/Blue.png"; adb push /tmp/sbh/pics/Green.png "$F/" >/dev/null
only five; open_board five
# where Undo is, from a change that is taken back; then again, and away and back before Undo's 8 seconds are over
dump; tap_text "1. " >/dev/null 2>&1; settle 3; tap_text "Take off the board" >/dev/null 2>&1; settle 1
dump; set -- $(at "=Undo"); UX=${1:-0}; UY=${2:-0}; echo "INFO Undo is at $UX,$UY"; shot taken_off_banner; adb shell input tap $UX $UY; bar_clear; settle 2; shot undone_banner; settle 7
dump; tap_text "1. " >/dev/null 2>&1; settle 3; dump; set -- $(at "Take off the board")
adb shell "input tap $1 $2; sleep 0.7; am start -a android.settings.SETTINGS >/dev/null; sleep 1.5; input keyevent 4; sleep 2.5; input tap $UX $UY"; settle 3; dump; shot undo_after_away
verdict "taken off, away and back, Undo: the card has its picture" "$(has "1. Red" && hasnt "1. Red, MISSING" && echo yes)"
# the same with something pinned from elsewhere before Undo: it stays, on the screen and in the file; and Redo after it
only five; open_board five
python3 -c '
import json
b = json.load(open("/tmp/sbh/boards/five.board.json", encoding="utf-8"))
b["cards"] = b["cards"][1:] + [dict(id="c6", kind="note", note="Pinned elsewhere")]; b["next"] = 7
json.dump(b, open("/tmp/pinned.json", "w"))'
adb push /tmp/pinned.json /data/local/tmp/pinned.json >/dev/null
dump; tap_text "1. " >/dev/null 2>&1; settle 3; dump; set -- $(at "Take off the board")
adb shell "input tap $1 $2; sleep 1; am start -a android.settings.SETTINGS >/dev/null; sleep 1.2; cat /data/local/tmp/pinned.json > $B/five.board.json; input keyevent 4; sleep 2.5; input tap $UX $UY"
settle 1; shot undo_pinned_elsewhere; dump
verdict "Undo with something pinned elsewhere since: the card is back and the pinned one stays" "$(has "1. Red" && has "6. Note: Pinned elsewhere" && echo yes)"
if tap_text "=Redo" >/dev/null 2>&1; then
    settle 3; dump; shot redo_pinned_elsewhere
    verdict "Redo after it: the card is off again and the pinned one stays" "$(hasnt ". Red" && has "5. Note: Pinned elsewhere" && echo yes)"
else echo "INFO Redo was gone before it could be pressed"; fi
J=$(card_json five); verdict "and it is in the file" "$(echo "$J" | grep -q "Pinned elsewhere" && echo yes)"
stands "Undo with something pinned elsewhere"

# ── 10. a change made while the boards are being read (the phone's file service held still for it) ──────────────────────
echo "--- 10 a change during a read"
only five; open_board five
pinned_elsewhere() {
    card_json five | python3 -c '
import json, sys
b = json.load(sys.stdin); b["cards"].append(dict(id="c%d" % b["next"], kind="note", note="Pinned elsewhere")); b["next"] += 1
json.dump(b, open("/tmp/five.json", "w"))'
    adb push /tmp/five.json "$B/five.board.json" >/dev/null
    adb shell 'kill -STOP $(pidof com.android.externalstorage)'
}
away_and_back pinned_elsewhere; settle 2; dump; tap_text "2. " >/dev/null 2>&1; settle 2; tap_text "Take off the board" >/dev/null 2>&1; settle 1
shot change_while_reading
adb shell 'kill -CONT $(pidof com.android.externalstorage)'; settle 8; dump; shot change_after_reading
J=$(card_json five); echo "$J" | cut -c1-600
verdict "the change made meanwhile is on the screen" "$(yes_if hasnt ". Green")"
verdict "the change is in the file, and so is what was pinned elsewhere" "$(echo "$J" | grep -q "Green.png" || { echo "$J" | grep -q "Pinned elsewhere" && echo yes; })"
stands "a change during a read"

# ── 11. the look of the phone changes (dark at sunset): the screen is made again ────────────────────────────────────────
echo "--- 11 made again"
adb shell "rm -f $B/*"; adb push /tmp/sbh/boards/alpha.board.json "$B/" >/dev/null
sed 's/"format"/"detect": true, "format"/; s/"name": "Beta"/"name": "Detect"/' /tmp/sbh/boards/beta.board.json > /tmp/beta.board.json
adb push /tmp/beta.board.json "$B/beta.board.json" >/dev/null
adb shell am force-stop "$PKG"; adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.library.StoryBoardActivity" --ez storyboard_detect true >/dev/null; wait_shown; settle 3
dump; tap_text "=Detect" >/dev/null 2>&1; settle 3; tap_text "Alpha" >/dev/null 2>&1; settle 3
dump; echo "INFO before: $(has "2. Note: Alpha note" && echo Alpha || echo other)"
adb shell cmd uimode night yes; settle 3; adb shell cmd uimode night no; settle 6; dump; shot made_again
verdict "the board that was open is still the one shown" "$(yes_if has "2. Note: Alpha note")"

# ── 12. the folder out of reach ─────────────────────────────────────────────────────────────────────────────────────────
echo "--- 12 the folder away"
only five; open_board five
folder() { adb shell am start -n "$DOOR" -e room folder-away -e state "$1" >/dev/null; settle 3; }
folder on; adb shell am start -a android.settings.SETTINGS >/dev/null; settle 2; key 4; settle 5; dump; shot folder_away
if ! resumed | grep -q StoryBoardActivity; then resumed; fi
verdict "with the folder away no dead cards stay behind the message" "$(has "Choose the Joy Creator folder" && hasnt "1. Red" && echo yes)"
folder off; adb shell am start -a android.settings.SETTINGS >/dev/null; settle 2; key 4; settle 5; dump; shot folder_back
verdict "and the board is back with it" "$(yes_if has "1. Red")"

# ── 13. a full phone ────────────────────────────────────────────────────────────────────────────────────────────────────
echo "--- 13 a full phone"
only five; open_board five
FREE=$(adb shell df -k /data | tail -1 | awk '{print $4}')
adb shell "fallocate -l $((FREE - 900))K /data/local/tmp/fill.bin"
for k in 1 2 3 4 5 6 7 8; do adb shell "dd if=/dev/zero of=/data/local/tmp/fill$k.bin bs=4k count=400" >/dev/null 2>&1; done
adb shell df -k /data | tail -1
fdump; set -- $(at "2. "); adb shell input tap $1 $2; settle 3; fdump; set -- $(at "Take off the board"); adb shell input tap $1 $2; settle 1; shot full_change
settle 3
J=$(card_json five); echo "INFO on a full phone the file holds $(echo "$J" | grep -o '"kind"' | wc -l) cards"
verdict "a save that failed left the board whole" "$(echo "$J" | python3 -c 'import json,sys; print("yes" if len(json.load(sys.stdin)["cards"]) >= 4 else "")' 2>/dev/null)"
adb shell "rm -f /data/local/tmp/fill*"; settle 2
adb shell am start -a android.settings.SETTINGS >/dev/null; settle 2; key 4; settle 6; dump; shot room_again
verdict "with room again, the change made on the full phone is kept" "$(hasnt ". Green" && ! card_json five | grep -q "Green.png" && echo yes)"
only five; adb shell "rm $F/Green.png"; adb shell am force-stop "$PKG"
FREE=$(adb shell df -k /data | tail -1 | awk '{print $4}')
adb shell "fallocate -l $((FREE - 900))K /data/local/tmp/fill.bin"
for k in 1 2 3 4 5 6 7 8; do adb shell "dd if=/dev/zero of=/data/local/tmp/fill$k.bin bs=4k count=400" >/dev/null 2>&1; done
adb logcat -c; adb shell am start -n "$DOOR" -e room storyboard >/dev/null; settle 15; fdump; shot full_open
verdict "a full phone opens a board with a missing picture" "$(has "1. Red" && has "2. Green, MISSING" && echo yes)"
adb shell "rm -f /data/local/tmp/fill*"
stands "a full phone"

# ── 14. a save cut off between its two renames ──────────────────────────────────────────────────────────────────────────
echo "--- 14 a save cut off"
adb push /tmp/sbh/pics/Green.png "$F/" >/dev/null; only five; adb shell am force-stop "$PKG"
adb shell "cp $B/five.board.json $B/five.board.json.joytmp; mv $B/five.board.json $B/five.board.json.joyold"
open_board five; dump; shot cut_off; adb shell ls "$B"
verdict "a board whose save was cut off is there" "$(yes_if has "1. Red")"
stands "the end"
echo "script done"
