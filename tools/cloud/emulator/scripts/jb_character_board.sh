# W1-P026 character board (12-22): a drawing with three boards. The first is the body (head and hips pinned), the second is
# the mouth for "Aa", the third a face button. Open in Avatar Studio must save a character whose looks include that mouth,
# picked by the voice's sound, and that button; the button shows in the room and pressing it changes the picture.
. "$HERE_LIB/lib_owed.sh"
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
wait_front() { local i; for i in $(seq 1 "${2:-15}"); do front | grep -q "$1" && return 0; settle 3; done; return 1; }
pen() { adb shell input stylus swipe "$1" "$2" "$3" "$4" 500; settle 2; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
open_room joybrush; wait_front JoyBrushActivity || fail "JoyBrush did not open"
settle 6

board() {   # <tag> x0 y0 x1 y1
    tap_text "Tools — boards" >/dev/null || tap_text "Tools" >/dev/null; settle 3
    tap_text "=Image board" >/dev/null || { fail "no Image board row"; listing "tools_$1" 40; }
    settle 3; swipe "$2" "$3" "$4" "$5" 600; settle 3
    tap_text "=Apply" >/dev/null || { shot "$1_no_apply"; listing "$1_no_apply" 40; }
    settle 4; shot "board_$1"
}
board mouth 560 420 900 900
board face 160 420 500 900
# the body; the open mouth and the happy face where the face is on the body
pen 420 1150 680 1150; pen 550 1160 550 1700; pen 420 1350 680 1350
pen 680 560 780 560; pen 680 600 780 600
pen 260 520 300 560; pen 360 560 400 520
shot drawn

tap_text "Joybot" >/dev/null; settle 3
has "Puppet pins" || { tap_text "=Files" >/dev/null; settle 2; }
has "Puppet pins" || { tap_text "Joybot" >/dev/null; settle 3; tap_text "=Files" >/dev/null; settle 2; }
tap_text "Puppet pins" || { fail "no Puppet pins row"; listing menu 60; }
settle 4; shot pins; listing pins 80
if has "Other boards: make each a mouth"; then pass "the other boards are offered"; else fail "no character board strip"; fi
# which boards are offered, and as what: the first chip is chosen when the bar opens
names() { dump; python3 - <<'PY'
import re, xml.etree.ElementTree as E
seen = []
for n in E.parse("/tmp/ui.xml").getroot().iter("node"):
    d = n.get("content-desc", "")
    m = re.match(r"Choose what board (.+) is in the character$", d) or re.match(r"Board (.+) \(chosen\): pick", d)
    if m and m.group(1) not in seen: seen.append(m.group(1))
print("\n".join(seen))
PY
}
names > "$OUT/boards.txt"; cat "$OUT/boards.txt"
A=$(sed -n 1p "$OUT/boards.txt"); B=$(sed -n 2p "$OUT/boards.txt")
tap_text "is the mouth for the sound Aa" || fail "no Aa chip"
settle 2
tap_text "Choose what board $B is in the character" || fail "cannot choose the second board"
settle 2
tap_text "becomes a face with its own button" || fail "no Face button chip"
settle 2; shot assigned; listing assigned 80
tap_text "Pin Head" >/dev/null || tap_text "Pinning Head" >/dev/null; settle 1
# the pins go on the first board, wherever the bar's view shows it
tap 550 1160; settle 2
tap_text "Pin Hips" >/dev/null; settle 1; tap 550 1690; settle 2
shot pinned
swipe 1000 108 100 108 400; settle 2
if tap_text "Make a character from this drawing" && wait_front AvatarRoomActivity 20; then
    pass "the drawing opened in the Avatar room"; settle 6; shot avatar; listing avatar 120
else fail "did not reach the Avatar room: $(front)"; shot noavatar; fi
F=$(adb shell "grep -rl joybrushDrawing /sdcard/Documents/JoyCreatorTest 2>/dev/null" | tr -d '\r' | head -1); echo "character file: $F"
adb shell "cat '$F'" > /tmp/character.json
cp /tmp/character.json "$OUT/character.json"
python3 -c "import PIL" 2>/dev/null || pip3 install -q pillow --break-system-packages 2>&1 | tail -1
python3 - "$A" "$B" "$OUT" <<'PY'
import json, sys
def say(ok, what): print("VERDICT", "PASS" if ok else "FAIL", what)
try: d = json.load(open("/tmp/character.json", encoding="utf-8"))
except Exception as e: say(False, "the character file cannot be read: %s" % e); sys.exit()
shapes, by, trigs = [], [], []
def walk(o):
    if isinstance(o, dict):
        if "shape" in o: shapes.append(o["shape"])
        if "by" in o: by.append(o["by"])
        if "trig" in o: trigs.append(str(o["trig"]))
        for v in o.values(): walk(v)
    elif isinstance(o, list):
        for v in o: walk(v)
walk(d)
print("shapes", shapes, "by", by, "buttons", trigs)
say("Aa" in shapes and "viseme" in by, "board %s is the mouth the voice picks for Aa" % sys.argv[1])
# The pictures themselves: the body holds its own strokes only; each look holds the body and its own strokes.
import base64, os
from PIL import Image
pics, looks = d.get("pictures", {}), {}
def find(o):
    if isinstance(o, dict):
        if o.get("type") == "set" and any("shape" in k or "trig" in k for k in o.get("kids", [])):
            for k in o["kids"]: looks["mouth" if "shape" in k else "face" if "trig" in k else "body"] = k.get("img")
        for v in o.values(): find(v)
    elif isinstance(o, list):
        for v in o: find(v)
find(d)
ink, box = {}, {}
for n, r in looks.items():
    f = os.path.join(sys.argv[3], "look_%s.png" % n)
    open(f, "wb").write(base64.b64decode(pics[r].split(",", 1)[1]))
    a = Image.open(f).convert("RGBA").getchannel("A")
    ink[n], box[n] = sum(a.histogram()[40:]), a.getbbox()
print("ink", ink, "boxes", box)
say(len(ink) == 3 and ink["body"] > 0 and ink["mouth"] > ink["body"] and ink["face"] > ink["body"],
    "each look keeps the body and adds its own drawing: %s" % ink)
say(bool(box.get("body")) and box["body"][1] > 1000, "the body leaves the other boards out: %s" % (box.get("body"),))
say(bool(trigs) and sys.argv[2] in json.dumps(d, ensure_ascii=False), "board %s is a face button" % sys.argv[2])
PY
[ "$A" != "$B" ] && [ -n "$B" ] && pass "the boards have names of their own: $A, $B" || fail "the boards cannot be told apart: '$A' '$B'"
if [ -n "$B" ] && has "$B"; then
    pass "the face button is in the room"
else fail "the face button '$B' is not on the room's first screen"; fi
adb logcat -d | grep -E "FATAL EXCEPTION" | head -3
echo "script done"
