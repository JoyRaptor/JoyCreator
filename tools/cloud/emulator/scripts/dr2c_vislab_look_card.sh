# DR2-c (DOOR-2): a VisLab look in a REAL Joy Creator folder reaches the lobby as a "VISLAB LOOK" card, the card has a
# picture (the room's stand-in, never an empty grey box), and a tap opens VisLab on that look (not another one, and no
# "look gone" warning). Earlier proven only by reading the code: the emulator had no folder, so no look reached it.
. "$HERE_LIB/lib_app.sh"
PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1"; }
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
NAME="TEST Card Look"

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
choose_folder || echo "choose_folder stopped early"
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true
adb shell pm disable-user --user 0 com.google.android.documentsui >/dev/null 2>&1 || true

# where the app put its folder (the chosen one, or "Joy Creator" inside it)
ROOT=$(adb shell "find /sdcard/Documents/JoyCreatorTest -maxdepth 3 -type d -name Supplies" | tr -d '\r' | head -1)
ROOT=${ROOT%/Supplies}
[ -n "$ROOT" ] || ROOT=$(adb shell "find /sdcard/Documents/JoyCreatorTest -maxdepth 2 -type d -name 'Joy Creator'" | tr -d '\r' | head -1)
[ -n "$ROOT" ] || ROOT=/sdcard/Documents/JoyCreatorTest
echo "folder: $ROOT"; adb shell "ls -R '$ROOT' | head -40"

# a look file of the person's own, as VisLab writes them (Supplies/Looks/<Name>.vis.json)
python3 - "$NAME" <<'PY'
import json, sys
j = json.load(open('app/src/main/assets/vislab/scenes/brand-wash.vis.json', encoding='utf-8'))
j['id'] = 'test-card-look'; j['name'] = sys.argv[1]
json.dump(j, open('/tmp/look.vis.json', 'w', encoding='utf-8'), indent=2)
PY
adb shell mkdir -p "'$ROOT/Supplies/Looks'"
adb push /tmp/look.vis.json "/sdcard/Download/TEST_look.vis.json" >/dev/null
adb shell "cp /sdcard/Download/TEST_look.vis.json '$ROOT/Supplies/Looks/$NAME.vis.json'"
adb shell "ls -l '$ROOT/Supplies/Looks/'"

key KEYCODE_HOME; adb shell am force-stop "$PKG"; settle 3
adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room lobby >/dev/null; settle 12
shot lobby_with_look
dump lobby
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
# the recents row may need a swipe to bring the card in sight
if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$NAME" | grep -qv '^0$'; then
    XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "carry on with")
    if [ -n "$XY" ]; then set -- $XY; Y=$(( $2 + 200 )); for _ in 1 2 3; do swipe 800 $Y 150 $Y 400; settle 2; done; fi
    dump lobby_swiped; shot lobby_swiped
fi
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$NAME" | grep -qv '^0$'; then
    ok "the lobby shows a card for the look"
    python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "VISLAB LOOK" | grep -qv '^0$' && ok "the card says VISLAB LOOK" || bad "the card does not say VISLAB LOOK"
    F=$(ls -t "$OUT"/*.png | head -1)
    python3 - "$F" "$NAME" <<'PY'
import re, sys, xml.etree.ElementTree as ET
from PIL import Image, ImageStat
name = sys.argv[2].lower()
ns = [n for n in ET.parse('/tmp/ui.xml').getroot().iter('node')]
lab = next((n for n in ns if name in (n.get('text', '') + n.get('content-desc', '')).lower()), None)
x0, y0, x1, y1 = map(int, re.findall(r'\d+', lab.get('bounds')))
# the card's picture sits above its name; take the 120 px band above the label, the label's width
im = Image.open(sys.argv[1]).convert('RGB').crop((x0, max(0, y0 - 130), x1, y0 - 10))
sd = max(ImageStat.Stat(im).stddev)
print('card picture band', (x0, y0 - 130, x1, y0 - 10), 'colour spread %.1f' % sd)
sys.exit(0 if sd >= 6 else 1)
PY
    [ $? -eq 0 ] && ok "the card has a picture, not an empty grey box" || bad "the card's picture is one flat colour"
    adb logcat -c
    tap_text "$NAME" >/dev/null 2>&1
    # What the person sees: the room's title (beside "VisLab", top bar) must be the tapped look within 20 s of the tap,
    # however long the folder read takes (on a fresh folder it first copies ~40 built-in looks out: minutes here).
    # Old code (run 48872383631): "Sound City" for over a minute.
    TITLE=""
    for _ in $(seq 1 10); do
        sleep 2; dump vislab
        TITLE=$(python3 - "$NAME" <<'PY'
import re, sys, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    t = n.get('text', '')
    b = list(map(int, re.findall(r'\d+', n.get('bounds', '0,0,0,0'))))
    if t and b[3] < 260 and t.strip().lower() not in ('vislab', 'edit', 'demo song', 'microphone', 'a song'):
        print(t.strip()); break
PY
)
        [ "$TITLE" = "$NAME" ] && break
    done
    shot vislab_opened
    echo "room title: '$TITLE'"
    adb logcat -d | grep -a "VisLabRoom\|VisLabSession" | tail -6
    adb shell dumpsys activity activities | grep -a -q "VisLabActivity" && ok "the tap opened VisLab" || bad "the tap did not open VisLab"
    [ "$TITLE" = "$NAME" ] && ok "VisLab shows the tapped look within 20 s" || bad "VisLab shows '$TITLE', not the tapped look, 20 s after the tap"
    # and it stays on it while the rest of the folder is read (the full read must not swap it back)
    sleep 90; dump vislab_later; shot vislab_later
    LATER=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    t = n.get('text', '')
    b = list(map(int, re.findall(r'\d+', n.get('bounds', '0,0,0,0'))))
    if t and b[3] < 260 and t.strip().lower() not in ('vislab', 'edit', 'demo song', 'microphone', 'a song'):
        print(t.strip()); break
PY
)
    adb logcat -d | grep -a "VisLabRoom\|VisLabSession" | tail -4
    [ "$LATER" = "$NAME" ] && ok "still on the tapped look 90 s later" || bad "90 s later the room shows '$LATER'"
else
    bad "no card for the look in the lobby"
    # the Library is the other door to it
    adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library >/dev/null; settle 8
    shot library; dump library
    python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$NAME" | grep -qv '^0$' && echo "INFO the Library lists it" || echo "INFO the Library does not list it either"
fi

echo "dr2c_vislab_look_card: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
