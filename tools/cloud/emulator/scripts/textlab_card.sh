# TEXT-1 (12-08): a TextLab look on the lobby's Recent work row says "TEXTLAB LOOK" (it said "VISLAB LOOK") and plays
# its 5 x 4 preview sheet a frame at a time (it showed the whole sheet). No GPU room is opened: the look file and its
# sheet are put into the chosen Joy Creator folder by adb, as the room would leave them, and the lobby reads them.
. "$HERE_LIB/lib_app.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
shot lobby_after_folder
adb shell "find /sdcard/Documents/JoyCreatorTest -maxdepth 3 -type d | head -30"
ROOT=$(adb shell "find /sdcard/Documents/JoyCreatorTest -maxdepth 3 -type d -name Supplies" | tr -d '\r' | head -1)
ROOT=${ROOT%/Supplies}
[ -n "$ROOT" ] || ROOT=$(adb shell "ls -d /sdcard/Documents/JoyCreatorTest/*/ 2>/dev/null" | tr -d '\r' | head -1)
[ -n "$ROOT" ] || ROOT=/sdcard/Documents/JoyCreatorTest
ROOT=${ROOT%/}
echo "folder root: $ROOT"
REPO="$HERE_LIB/../../.."
python3 - "$REPO/app/src/main/assets/textlab/looks/neon-bar.text.json" /tmp/card.text.json /tmp/card.png <<'PY'
import json, struct, sys, zlib
look = json.load(open(sys.argv[1], encoding="utf-8"))
look["name"] = "Card Check"
look["sample"] = "CARD"
json.dump(look, open(sys.argv[2], "w", encoding="utf-8"))
# a 5 x 4 sheet of 64 px cells, each cell its own flat colour with its number of white bars: a played sheet changes colour,
# a sheet shown whole shows twenty small squares
cols, rows, c = 5, 4, 64
w, h = cols * c, rows * c
raw = bytearray()
for y in range(h):
    raw.append(0)
    for x in range(w):
        i = (y // c) * cols + x // c
        hue = i / 20.0
        r, g, b = int(255 * abs(hue * 6 - 3) / 3) % 256, int(255 * (1 - hue)), int(255 * hue)
        if (x % c) < 4 * ((i % 4) + 1) and (y % c) > 40:
            r = g = b = 255
        raw += bytes([r, g, b, 255])
def chunk(t, d):
    return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(bytes(raw))) + chunk(b"IEND", b"")
open(sys.argv[3], "wb").write(png)
PY
adb shell mkdir -p "'$ROOT/Supplies/Looks'"
adb push /tmp/card.text.json "$ROOT/Supplies/Looks/Card Check.text.json" >/dev/null
adb push /tmp/card.png "$ROOT/Supplies/Looks/Card Check.5x4.sprite.png" >/dev/null
adb shell "ls -l '$ROOT/Supplies/Looks/'"
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 12
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 6
shot lobby_card_a
settle 1
shot lobby_card_b
dump lobby
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "card check" | head -5
if grep -q "Card Check, TITLESCREEN LOOK" /tmp/ui.xml; then echo "RESULT label: TITLESCREEN LOOK (pass)"
elif grep -q "Card Check, MUSICSCAPE LOOK" /tmp/ui.xml; then echo "RESULT label: MUSICSCAPE LOOK (FAIL)"
else echo "RESULT label: card not found"; fi
echo "script done"
