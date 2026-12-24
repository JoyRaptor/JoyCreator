# STU-1te: a paused film must show the SAME picture after Home and back: a plain clip, a sped-up one (which must also
# still play at its speed), the middle of a dissolve and of a shader blend, a two-clip film, and with a title on it.
. "$HERE_LIB/lib_edge_studio.sh"
pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
SIZE=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); W=${SIZE%x*}; H=${SIZE#*x}
back_in() { key KEYCODE_APP_SWITCH; sleep 2; key KEYCODE_APP_SWITCH; sleep 3; }
# same <a> <b>: how many points of the film changed between two pictures (its burned-in clock is in it)
same() {
    python3 - "$OUT" "$1" "$2" <<'PY'
import glob, sys
from PIL import Image, ImageChops
def film(k):
    im = Image.open(sorted(glob.glob(sys.argv[1] + "/*_" + k + ".png"))[-1]).convert("RGB"); w, h = im.size
    return im.crop((0, int(h * .20), w, int(h * .46)))
a, b = film(sys.argv[2]), film(sys.argv[3])
d = sum(1 for p in ImageChops.difference(a, b).getdata() if max(p) > 48)
print(d)
PY
}
park() { swipe $((W * 7 / 10)) "$TY" $((W * 7 / 10 - $1)) "$TY" 1200; settle 6; }   # drag the timeline: the playhead goes on by about $1 / 100 s
open_it() {
    open_studio "$1"; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done; settle 4
    in_studio || { say "FAIL $1 did not stay open (look for a 16 MB heap in logcat.txt)"; return 1; }
    TY=$(bounds editor_timeline_view | awk '{print int(($2 + $4) / 2)}'); [ -n "$TY" ] || { say "FAIL $1: no timeline found"; return 1; }
}
# home_and_back <name> <what>: the check itself
home_and_back() {
    shot "h_$1_before"; key KEYCODE_HOME; sleep 4; back_in; settle 5; shot "h_$1_after"
    local d; d=$(same "h_$1_before" "h_$1_after"); echo "  $1: points of the film that changed: $d"
    [ "${d:-99999}" -lt 400 ] && r=1 || r=0; yes_no "$2: the same picture after Home and back ($d points changed)" $r
}
# pace: how fast the film's position runs against the clock while it plays, from the editor's own log
pace() {
    tap_text btn_play_pause >/dev/null 2>&1; sleep 1; adb logcat -c; sleep 6
    adb logcat -d -v epoch | grep -a "PHDIAG" | grep -a "playing=true" > /tmp/pace.txt
    tap_text btn_play_pause >/dev/null 2>&1; settle 2
    python3 - <<'PY'
import re
p = []
for l in open("/tmp/pace.txt", errors="replace"):
    t = re.search(r"(\d+\.\d+)", l); q = re.search(r"playerPos=(\d+)", l)
    if t and q: p.append((float(t.group(1)), int(q.group(1))))
print("%.2f" % ((p[-1][1] - p[0][1]) / 1000.0 / (p[-1][0] - p[0][0])) if len(p) > 3 and p[-1][0] > p[0][0] else -1)
PY
}

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
vid long 640x360 20
ffmpeg -loglevel error -y -f lavfi -i "color=c=0x2828C8:size=640x360:rate=30:duration=10" -c:v libx264 -pix_fmt yuv420p $M/blue.mp4
proj TEST-plain '{"clips":[c("long",20000)]}'
proj TEST-fast '{"clips":[c("long",20000,speedMultiplier=2.0)]}'
proj TEST-two '{"clips":[c("long",20000),c("blue",10000,1)]}'
proj TEST-dissolve '{"clips":[c("long",8000),c("blue",10000,1)],"clipsOverlapAtTransitions":True,"transitions":[{"type":"CROSS_DISSOLVE","durationMs":7000,"clipIndex":0}]}'
proj TEST-shader '{"clips":[c("long",8000),c("blue",10000,1)],"clipsOverlapAtTransitions":True,"transitions":[{"type":"GL_SHADER","durationMs":7000,"clipIndex":0,"glTransitionId":"cross_dissolve"}]}'
proj TEST-title '{"clips":[c("long",20000)],"textOverlays":[t(1,"Title",0.8,endMs=20000)]}'

if open_it TEST-plain; then park 450; home_and_back plain "a plain clip"; fi; calm plain
if open_it TEST-fast; then
    park 450; home_and_back fast "a clip at 2x"
    v=$(pace); echo "  the film runs at ${v}x after coming back"
    python3 -c "import sys; sys.exit(0 if 1.6 < float('$v') < 2.4 else 1)" && r=1 || r=0; yes_no "a clip at 2x still plays at 2x after Home and back (measured $v)" $r
fi; calm fast
if open_it TEST-two; then park 450; home_and_back two "a film of two clips"; fi; calm two
if open_it TEST-dissolve; then park 450; home_and_back dissolve "inside a dissolve"; fi; calm dissolve
if open_it TEST-shader; then park 450; home_and_back shader "inside a shader blend"; fi; calm shader
if open_it TEST-title; then park 450; home_and_back title "a film with a title"; fi; calm title
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
