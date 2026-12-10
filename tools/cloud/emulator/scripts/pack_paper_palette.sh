# P036 / PACK-b: a Joy pack holding one palette and two papers (a flat one and a pictured one). Install it, then find
# the papers at the end of JoyBrush's Paper sheet and the palette in the full colour picker. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
rm -rf /tmp/pp && mkdir -p /tmp/pp/papers /tmp/pp/palettes
cat > /tmp/pp/joypack.json <<'J'
{"format":"joy.pack/1","id":"agent.test-papers","name":"TEST paper pack","author":"agent","version":"1.0",
 "contents":[{"socket":"palette","file":"palettes/TEST Embers.palette.json"},
             {"socket":"paper","file":"papers/TEST Sand.paper.json"},
             {"socket":"paper","file":"papers/TEST Stripes.paper.json"}]}
J
cat > "/tmp/pp/palettes/TEST Embers.palette.json" <<'J'
{"format":"joy-palette","version":1,"name":"TEST Embers","colours":["#FF4400","#AA0000","#FFB000","#3A0A00","#FFE7C2"]}
J
cat > "/tmp/pp/papers/TEST Sand.paper.json" <<'J'
{"format":"joy-paper","version":1,"look":{"id":"sand","name":"TEST Sand","base":"#D9C9A3"}}
J
cat > "/tmp/pp/papers/TEST Stripes.paper.json" <<'J'
{"format":"joy-paper","version":1,"look":{"id":"stripes","name":"TEST Stripes","base":"#8090C0","file":"stripes.png",
 "mean":"#8090C0","texelPx":2,"hexTexels":128}}
J
# A 256 px striped picture, written without any imaging library.
python3 -I - <<'P'
import struct, zlib
w = h = 256
rows = b''.join(b'\x00' + b''.join((bytes((40, 60, 140)) if (x // 16) % 2 else bytes((200, 210, 240))) for x in range(w)) for y in range(h))
def chunk(t, d): return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(rows)) + chunk(b'IEND', b'')
open('/tmp/pp/papers/stripes.png', 'wb').write(png)
P
python3 -I tools/joypack/make_pack.py /tmp/pp /tmp/test_papers.joypack
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
adb push /tmp/test_papers.joypack /sdcard/Download/test_papers.joypack >/dev/null
adb shell am start -n "$PKG/cc.joycreator.textlab.PackOpenActivity" -a android.intent.action.VIEW -d file:///sdcard/Download/test_papers.joypack -t application/octet-stream >/dev/null
settle 7; shot pack_ask
tap_text "=Install" || tap_text "Install"; settle 6; shot pack_installed
echo "== pack folder"; adb shell "find /sdcard/Documents/JoyCreatorTest -path '*Packs*'" | head -20
tap_text "=OK" >/dev/null 2>&1; tap_text "=Done" >/dev/null 2>&1; settle 2
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 12
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot jb_canvas

echo "== the papers"
if ! tap_text "Paper — tap to change" >/dev/null 2>&1; then
    tap_text "=Layers" >/dev/null 2>&1; settle 3
    tap_text "Paper — tap to change" >/dev/null 2>&1
fi
settle 5; shot paper_sheet; dump paper_sheet
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "TEST Sand"
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "TEST Stripes"
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "TEST" | head
# The sheet scrolls sideways; the added papers come after the shipped ones.
# The Background row's circles sit at about y 1335 on the phone profile (screen 1080x2220, the 12-10 shot).
found=""
for i in $(seq 1 14); do
    dump paper_scroll >/dev/null 2>&1
    if python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -q "Use TEST Stripes"; then found=1; break; fi
    swipe 1000 1335 100 1335 250; settle 1
done
shot paper_row_end; dump paper_row_end
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "TEST" | head
[ -n "$found" ] && tap_text "Use TEST Stripes paper" || echo "TEST PAPERS NOT IN THE SHEET"
settle 4; shot paper_stripes_chosen; dump paper_stripes_chosen
key 4; settle 2; shot paper_on_canvas

echo "== the palette"
tap_text "Colour — tap to pick" || echo "NO colour swatch"
settle 3; shot colour_wheel
tap_text "More colours" || echo "NO More colours row"
settle 4; shot colour_full; dump colour_full
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Palette TEST Embers"
tap_text "Colour #FFB000" || echo "PALETTE COLOUR NOT LISTED"
settle 2; shot colour_from_palette
adb logcat -d -s AndroidRuntime:E JoyBrushSupplies:W | tail -30
echo "script done"
