# VOX-3f: the Rendering animation on Studio's export screen, everything it promises: it moves while the film is made, the percentage and
# Cancel stay on the screen upright and turned (also when turned in the middle), it holds the still when the phone's animations are off,
# and it stops when the screen is hidden or the film is done. Run it on "both" (phone and tablet). Emulator only: it turns the screen.
. "$HERE_LIB/lib_edge_studio.sh"
pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
ORIG_SCALE=$(adb shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r')
put_back() { adb shell settings put global animator_duration_scale "${ORIG_SCALE:-0}"; adb shell settings put system user_rotation 0; }
trap put_back EXIT
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 4; }
moves() { adb shell settings put global animator_duration_scale "$1"; }
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
frames() {   # how many frames the app draws in 4 s
    adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1; sleep 4
    adb shell dumpsys gfxinfo $PKG | grep -m1 "Total frames rendered" | grep -oE "[0-9]+" | head -1
}
in_place() {   # <name>: percentage and Cancel whole on the screen, below the bar on top, in this order
    dump "$1"; python3 - /tmp/ui.xml "$HERE_LIB" "$(adb shell dumpsys window displays | grep -m1 -oE 'cur=[0-9]+x[0-9]+' | cut -d= -f2)" <<'PY'
import sys
sys.path.insert(0, sys.argv[2]); import uia
W, H = map(int, sys.argv[3].split("x")); at = {n["rid"].split("/")[-1]: n["b"] for n in uia.nodes(sys.argv[1])}
p, c, b = at.get("export_progress_percent"), at.get("btn_cancel_export"), at.get("export_btn_back")
print("  screen", W, H, "percentage", p, "Cancel", c, "back", b)
ok = p and c and b and p[1] >= b[3] and c[1] >= p[3] and c[3] <= H and c[2] <= W and c[3] - c[1] > 60
print("PLACE_OK" if ok else "PLACE_BAD")
PY
}
green() {   # the middle of the sheet's green "Export now", found in a picture: Joybot on the sheet never holds still, so its words often cannot be read
    adb exec-out screencap -p > /tmp/sheet.png
    python3 - <<'PY'
from PIL import Image
im = Image.open("/tmp/sheet.png").convert("RGB"); w, h = im.size; px = im.load(); rows = {}
for y in range(h // 2, h, 4):
    xs = [x for x in range(0, w, 4) if px[x, y][1] > 220 and 40 < px[x, y][0] < 170 and 120 < px[x, y][2] < 200]
    if len(xs) * 4 > w * .06: rows[y] = xs
if rows:
    ys = sorted(rows); xs = sorted(rows[ys[len(ys) // 2]]); print(xs[len(xs) // 2], ys[len(ys) // 2])
PY
}
start_export() {   # with the animations off; true once the export screen is really up
    local i at
    for i in 1 2 3 4 5 6; do
        has export_progress_percent && return 0
        [ $((i % 2)) = 1 ] && { has "Export now" || { tap_text btn_export >/dev/null 2>&1; settle 3; }; tap_text "Export now" >/dev/null 2>&1; settle 3; continue; }
        at=$(green); echo "  green button: ${at:-not found}"; [ -n "$at" ] && tap $at; settle 3
    done
    has export_progress_percent && return 0
    say "FAIL the export did not start"; shot not_started; exit 1
}
back_in() { key KEYCODE_APP_SWITCH; sleep 2; key KEYCODE_APP_SWITCH; sleep 3; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
mkdir -p $M; vid long 1280x720 6
proj TEST-render '{"clips":[c("long",6000)]}'
open_studio TEST-render; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done
settle 4; adb logcat -c

in_studio || { say "FAIL Studio did not stay open (look for a 16 MB heap in logcat.txt)"; exit 1; }

moves 1; e=$(frames); echo "  frames in 4 s in the plain editor, before any export: $e"   # the editor itself never draws nothing
# 1. the phone's animations are off: the still picture; places upright and turned
moves 0; start_export
shot r1_still_a; sleep 2; shot r1_still_b
in_place r1_upright | tee /tmp/p1; grep -q PLACE_OK /tmp/p1 && r=1 || r=0; yes_no "upright: the percentage and Cancel are in place" $r
rot 1; shot r2_turned_still
in_place r2_turned | tee /tmp/p2; grep -q PLACE_OK /tmp/p2 && r=1 || r=0; yes_no "turned in the middle: the percentage and Cancel are in place" $r
rot 0
tap_text btn_cancel_export >/dev/null 2>&1; settle 3; shot r3_cancelled; dump r3_cancelled
n=$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "export_progress_percent"); echo "  percentage still in the list after Cancel: $n"

# 2. animations on: hidden it draws nothing, back in front it moves, upright and turned
start_export
key KEYCODE_HOME; moves 1; sleep 2; h=$(frames); echo "  frames in 4 s behind the home screen: $h"
[ "${h:-99}" -le 2 ] && r=1 || r=0; yes_no "hidden behind the home screen it draws nothing" $r
back_in
for i in 1 2 3 4; do shot "r4_moving_$i"; sleep 0.3; done
rot 1; shot r5_turned_moving_1; sleep 0.4; shot r5_turned_moving_2; rot 0
f=$(frames); echo "  frames in 4 s while it moves: $f"
for i in $(seq 1 60); do moves 0; has "=100%" && break; moves 1; sleep 4; done
has "=100%" && r=1 || r=0; yes_no "the export finishes" $r
moves 1; key KEYCODE_HOME; sleep 1; back_in; sleep 6; shot r7_done
d=$(frames); echo "  frames in 4 s on the finished screen: $d"
[ "${d:-99}" -le $(( ${e:-0} + 6 )) ] && r=1 || r=0; yes_no "the film is done: no more is drawn than in the plain editor ($d against $e)" $r
rot 1; shot r8_done_turned; rot 0
calm "the whole walk"
python3 - "$OUT" <<'PY'
import glob, sys
from PIL import Image, ImageChops
def pic(k): return Image.open(sorted(glob.glob(sys.argv[1] + "/*_" + k + ".png"))[0]).convert("RGB")
def film(im): w, h = im.size; return im.crop((int(w * .2), int(h * .1), int(w * .8), int(h * .45)))
def differ(a, b): return sum(1 for p in ImageChops.difference(film(a), film(b)).getdata() if max(p) > 60)
print("film area, pixels changed: animations off", differ(pic("r1_still_a"), pic("r1_still_b")), "on", [differ(pic("r4_moving_%d" % i), pic("r4_moving_%d" % (i + 1))) for i in (1, 2, 3)])
PY
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
