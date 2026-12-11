# STU-UNDO-a: Undo and Redo across reopening, on a TEST project the debug door makes (seed_test) and removes
# (studio-cleanup-test), as the Note 9 queue check does. Note 9 queue 36 (12-10) got the launcher with a "Complete action
# using: Files / Material Files" chooser after the seed door instead of Studio; this shows what the emulator does.
# Each leave is checked in the project's own files (run-as, read only): clips/texts in project.json, undo/redo steps in
# undo_history.json. Prints VERDICT lines.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
NAME="TEST undo reopen agent 0000"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
front() { adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity|ResumedActivity:'; }
in_studio() { front | grep -q FaditorEditorActivity; }
starts() { adb logcat -d -v time | grep -E "START u0|Displayed|StudioTestSeed|RoomDoor|FATAL|Fatal signal|ResolverActivity|ChooserActivity" | tail -${1:-20}; }
state() {   # state <tag>: "clips texts undo redo" from the project's files
    adb shell run-as "$PKG" cat "files/faditor/projects/$ID/project.json" > "$OUT/$1.project.json" 2>/dev/null
    adb shell run-as "$PKG" cat "files/faditor/projects/$ID/undo_history.json" > "$OUT/$1.undo_history.json" 2>/dev/null
    python3 - "$OUT/$1.project.json" "$OUT/$1.undo_history.json" <<'PY'
import json, sys
try:
    t = json.load(open(sys.argv[1])).get("timeline", {})
    c, x = len(t.get("clips") or []), len(t.get("textOverlays") or [])
except Exception:
    c, x = -1, -1
try:
    h = json.load(open(sys.argv[2]))
    u = sum(1 for e in h if "snapshot" in e); r = sum(1 for e in h if "redoAfter" in e)
except Exception:
    u, r = 0, 0
print(c, x, u, r)
PY
}
expect() {  # expect <tag> <want "clips texts undo redo"> <what>
    local got; got=$(state "$1")
    if [ "$got" = "$2" ]; then say "VERDICT PASS $3 ($got)"; else say "VERDICT FAIL $3: clips texts undo redo = $got, want $2"; fi
}
leave() { tap_text "Back to your projects" >/dev/null 2>&1 || key 4; settle 6; }
open_named() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell "am start -n $DOOR -e room studio --es project '$NAME'" >/dev/null 2>&1
    settle 10
}
has_toolbar() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Multi-select" | grep -qv '^0$'; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 2; key 4; settle 2
adb shell am force-stop "$PKG"; settle 2      # cold, as on the phone
adb logcat -c

# 1. make the TEST project and open it
adb shell "am start -n $DOOR -e room studio --es seed_test '$NAME'" > /tmp/start.txt 2>&1
settle 10
ID=$(adb logcat -d -s StudioTestSeed | sed -n 's/.*seeded project=\([^ ]*\) .*/\1/p' | tail -1)
shot seeded
echo "front: $(front)"; starts
if in_studio && [ -n "$ID" ]; then say "VERDICT PASS seed_test opens Studio on the new TEST project"
else say "VERDICT FAIL seed_test: front is $(front), id '$ID'"; fi
[ -n "$ID" ] || exit 0
expect s1 "1 0 0 0" "the seeded project: one clip, no text, no steps"

# 2. add a text, close its editor, leave
# The bottom bar is one scrolling row (FaditorToolRegistry order: ... Split, Delete, Duplicate, Add, Sticker, Text, ...);
# Text sits off screen to the right on a phone, so slide the row left until it shows.
# Touch the tool's icon, never its label: the label row lies in the bottom strip where a touch can bring the system bar up
# (run 48718513538: a label-row swipe + tap ended on "Close Editor?"). icon_xy <needle> prints "x y" of the icon.
icon_xy() {
    python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "$1" | head -2 >&2
    python3 - "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[1])
import uia
# skip 0x0 copies: the dump also holds a laid-out-empty "Text"/"Split" at (0,0); tapping it hits the back arrow
ms = [n for n in uia.match(uia.nodes("/tmp/ui.xml"), sys.argv[2]) if n["b"][3] > n["b"][1] and n["b"][2] > n["b"][0]]
if ms:
    x0, y0, x1, y1 = ms[0]["b"]
    h = y1 - y0
    print((x0 + x1) // 2, y0 + int(h * 0.35) if h > 80 else y0 - 25)
PY
}
text_into_view() {
    local i xy
    for i in 1 2 3 4; do
        dump >/dev/null
        [ -n "$(icon_xy "=Text" 2>/dev/null)" ] && return 0
        xy=$(icon_xy "=Split"); echo "split icon at $xy"
        [ -n "$xy" ] || return 1
        swipe 900 "${xy#* }" 300 "${xy#* }" 500; settle 3
    done
    dump >/dev/null
    [ -n "$(icon_xy "=Text" 2>/dev/null)" ]
}
# tap_vis <needle>: tap the first on-screen match (a 0x0 copy would tap the top-left back arrow)
tap_vis() { dump >/dev/null; local xy; xy=$(icon_xy "$1"); [ -n "$xy" ] && tap ${xy% *} ${xy#* }; }
tapped_text() {
    text_into_view || return 1
    local xy; xy=$(icon_xy "=Text"); echo "text icon at $xy"
    [ -n "$xy" ] && tap ${xy% *} ${xy#* }
}
tapped_text || say "VERDICT FAIL no Text button"
settle 3; shot text_editor
key 4; settle 2
has_toolbar || { key 4; settle 2; }
shot text_added
leave
expect s3 "1 1 1 0" "after adding a text: clip and text saved, one undo step"

# 3. reopen, Undo once, leave
open_named; shot reopen1
in_studio || say "VERDICT FAIL reopen 1: front is $(front)"
tap_vis "=Undo" || say "VERDICT FAIL no Undo button"
settle 3; shot undone
leave
expect s5 "1 0 0 1" "one Undo took only the text; the step is kept for Redo"

# 4. reopen, Redo, leave
open_named; shot reopen2
tap_vis "=Redo" || say "VERDICT FAIL no Redo button"
settle 3; shot redone
leave
expect s7 "1 1 1 0" "Redo after reopening brought the text back"

# 5. reopen once more
open_named; shot reopen3
leave
expect s8 "1 1 1 0" "reopened again: clip and text both there"

key 3; settle 2
adb shell "am start -n $DOOR -e room studio-cleanup-test --es project '$NAME'" >/dev/null 2>&1
settle 6
if adb logcat -d -s StudioTestSeed | grep -q "removed=1"; then say "VERDICT PASS cleanup"; else say "VERDICT FAIL cleanup"; fi
starts 40
