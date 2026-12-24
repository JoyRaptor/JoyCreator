# DR2-d (DOOR-2): the lobby header at the Fold 4 cover screen's width (~411dp). The cycling stat line once drew over
# the word CREATOR, because the transparent wordmark holding its place is narrower than the drawn lettering
# (LobbyFragment.fitBanner now reserves the lettering's width, BANNER_INK_END = 0.57 of the art). The test Fold cannot
# be folded (broken screen; never change its fold state), so the cover width is made here: the emulator only.
# Checks, for a picture-only project and with none:
#   - the stat line's box starts at or right of where the drawn lettering ends (banner art 1202x184, 57%),
#   - the lobby hero is not one flat colour (the Fold's "plain grey box").
. "$HERE_LIB/lib_app.sh"
PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1"; }

python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true

# Fold 4 cover: 904x2316 at density 352 = 411dp wide
adb shell wm size "${DR2D_SIZE:-904x2316}"
adb shell wm density "${DR2D_DENSITY:-352}"
adb shell wm size; adb shell wm density
settle 3

header_check() {   # $1 = name
    dump "$1"
    python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
name = sys.argv[1]
def box(rid):
    for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
        if n.get('resource-id', '').endswith(':id/' + rid):
            return list(map(int, re.findall(r'\d+', n.get('bounds'))))
    return None
ban, stat, word = box('lobby_banner'), box('lobby_stat'), box('lobby_wordmark')
print(name, 'banner', ban, 'stat', stat, 'wordmark', word)
if not ban or not stat:
    print('FAIL', name, ': no banner or stat line in the dump'); sys.exit(1)
ink_end = ban[0] + (ban[3] - ban[1]) * 1202.0 / 184.0 * 0.57
print(name, 'drawn lettering ends at x=%.0f, stat starts at x=%d' % (ink_end, stat[0]))
# 4 px slack for rounding (the reserve subtracts the chrome's padding, then rounds)
if stat[0] + 4 < ink_end:
    print('FAIL', name, ': the stat line starts %.0f px inside the drawn word CREATOR' % (ink_end - stat[0])); sys.exit(1)
print('PASS', name, ': the stat line starts right of the drawn lettering')
PY
}

hero_check() {   # $1 = name, $2 = screenshot file
    dump "$1_hero"
    python3 - "$2" <<'PY'
import re, sys, xml.etree.ElementTree as ET
from PIL import Image, ImageStat
hero = None
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    if n.get('resource-id', '').endswith(':id/lobby_hero'):
        hero = list(map(int, re.findall(r'\d+', n.get('bounds')))); break
if not hero or hero[2] - hero[0] < 20 or hero[3] - hero[1] < 20:
    print('FAIL no lobby hero on screen', hero); sys.exit(1)
im = Image.open(sys.argv[1]).convert('RGB').crop(tuple(hero))
sd = max(ImageStat.Stat(im).stddev)
print('hero', hero, 'colour spread (largest channel stddev) %.1f' % sd)
if sd < 6:
    print('FAIL the hero is one flat colour (stddev %.1f)' % sd); sys.exit(1)
print('PASS the hero is a picture, not a flat box')
PY
}

# 1. a fresh lobby, nothing made yet
through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot cover_lobby_empty
header_check empty && ok "empty lobby: stat right of CREATOR" || bad "empty lobby: stat over CREATOR"
# the stat cycles every few seconds; look at two more of its lines
for k in 1 2; do settle 4; header_check "empty_$k" && ok "empty lobby, stat line $k" || bad "empty lobby, stat line $k over CREATOR"; done

# 2. a picture-only project (the cause found for the Fold's grey box), then back to the lobby
if seed_picture_project; then
    # seeding turned the system file picker back on, which makes the app ask for its folder: off again (as run.sh does)
    adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true
    adb shell pm disable-user --user 0 com.google.android.documentsui >/dev/null 2>&1 || true
    key KEYCODE_HOME; adb shell am force-stop "$PKG"; settle 3
    adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room lobby >/dev/null; settle 8
    shot cover_lobby_project
    F=$(ls -t "$OUT"/*cover_lobby_project.png | head -1)
    header_check project && ok "lobby with a project: stat right of CREATOR" || bad "lobby with a project: stat over CREATOR"
    hero_check project "$F" && ok "the hero shows the project's picture" || bad "the hero is a flat box"
else
    bad "could not seed a picture-only project"
fi

adb shell wm size reset; adb shell wm density reset
echo "dr2d_cover_width: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
