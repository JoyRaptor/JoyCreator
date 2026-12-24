# Helpers for the 12-22 Studio row checks (STU-8v, W1-P009, W1-P011, W1-P005). Source after lib_app.sh.
# A project is made by the debug door from TEST films/sounds, its saved file edited on the PC, then reopened; every
# verdict reads the saved project (the editor saves 3 s after an edit), not the screen.
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
PROJ="files/faditor/projects"
MEDIA="/sdcard/Android/data/$PKG/files"
FAILS=0
say() { echo "$1"; echo "$1" >> "$OUT/result.txt"; case "$1" in FAIL*) FAILS=$((FAILS + 1));; esac; }
check() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
finish() {
    adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
    # (ours only: Google Play services crashes by itself on these images)
    grep -A1 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG" && say "FAIL a crash: see logcat.txt"
    say "$([ "$FAILS" = 0 ] && echo "ALL PASS" || echo "$FAILS FAILED")"
    exit "$([ "$FAILS" = 0 ] && echo 0 || echo 1)"
}

# tap_seen <needle>: tap the first match that is really on screen (a hidden view reports a zero box at 0,0: run
# 51045441606 tapped the Back arrow that way and left the editor); returns 1 when none is
tap_seen() {
    local xy
    dump
    xy=$(python3 - /tmp/ui.xml "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
for n in uia.match(uia.nodes(sys.argv[1]), sys.argv[3]):
    x0, y0, x1, y1 = n["b"]
    if x1 - x0 > 4 and y1 - y0 > 4 and y0 > 60:
        print(n["cx"], n["cy"]); break
PY
)
    [ -n "$xy" ] || return 1
    echo "tap '$1' at $xy"; tap $xy
}

need_ffmpeg() { command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }; }
# film <name> <seconds> <tone Hz>: a TEST film with a running picture and a tone, pushed where the app can read it
film() {
    ffmpeg -v error -f lavfi -i "testsrc2=s=480x270:r=30:d=$2" -f lavfi -i "sine=f=$3:d=$2" -c:v libx264 -preset ultrafast \
        -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart -y "/tmp/$1.mp4" && adb push "/tmp/$1.mp4" "$MEDIA/$1.mp4" >/dev/null
}
# sound <name> <seconds> <tone Hz>: a TEST sound file
sound() {
    ffmpeg -v error -f lavfi -i "sine=f=$3:d=$2" -c:a aac -b:a 96k -y "/tmp/$1.m4a" && adb push "/tmp/$1.m4a" "$MEDIA/$1.m4a" >/dev/null
}

pid_of() {
    local d
    for d in $(adb shell run-as "$PKG" ls "$PROJ" | tr -d '\r'); do
        adb exec-out run-as "$PKG" cat "$PROJ/$d/project.json" 2>/dev/null | grep -q "\"TEST $1" && { echo "$d"; return; }
    done
}
pj() { adb exec-out run-as "$PKG" cat "$PROJ/$PID/project.json" 2>/dev/null; }
# make_project <name> <video list or ""> <audio list or "">: PID is set to the new project's id
make_project() {
    adb shell am force-stop "$PKG"; settle 2
    local args=(-e room studio-new -e name "$1")
    [ -n "$2" ] && args+=(-e video "$2")
    [ -n "$3" ] && args+=(-e audio "$3")
    adb shell am start -n "$DOOR" "${args[@]}" >/dev/null
    settle 25
    for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done
    key KEYCODE_BACK; settle 4
    adb shell am force-stop "$PKG"; settle 2
    PID=$(pid_of "$1")
    [ -n "$PID" ]
}
# put_project <file.json>: write it as the project's saved file (editor closed)
put_project() {
    adb shell am force-stop "$PKG"; settle 1
    adb push "$1" /data/local/tmp/TEST_rows.json >/dev/null
    adb shell "run-as $PKG cp /data/local/tmp/TEST_rows.json $PROJ/$PID/project.json"
}
open_project() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$DOOR" -e room studio -e project_id "$PID" >/dev/null
    settle 15
    for l in "Got it" "Not now"; do tap_text "=$l" >/dev/null 2>&1; done
    dump; TL=$(python3 -c '
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if n.get("resource-id", "").endswith("editor_timeline_view"): print(*re.findall(r"\d+", n.get("bounds"))); break')
    [ -n "$TL" ] && read -r TX0 TY0 TX1 TY1 <<<"$TL"
    [ -n "$TL" ]
}
# seek <percent>: the playhead to that share of the film, from the overview strip (the timeline's top edge)
seek() { tap $(( TX0 + (TX1 - TX0) * $1 / 100 )) $(( TY0 + (TY1 - TY0) * 4 / 100 )); settle 2; }
# clock_ms: the transport clock (mm:ss) in ms, from a fresh dump; -1 when none
clock_ms() {
    dump; python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import re, sys
sys.path.insert(0, sys.argv[2])
import uia
for n in uia.nodes(sys.argv[1]):
    for t in (n["text"], n["desc"]):
        m = re.fullmatch(r"(\d{1,2}):(\d{2})(?:\.(\d+))?", t.strip())
        if m and n["cx"] < 300:
            print(int(m.group(1)) * 60000 + int(m.group(2)) * 1000 + (int((m.group(3) + "00")[:3]) if m.group(3) else 0)); sys.exit()
print(-1)
PY
}

vt() { adb shell dumpsys activity top > /tmp/top.txt 2>/dev/null; [ -n "${1:-}" ] && cp /tmp/top.txt "$OUT/top_$1.txt"; true; }
vbox() { python3 "$HERE_LIB/viewtree.py" /tmp/top.txt box "$1"; }
drawer_up() { vt; [ -n "$(vbox ObjectDrawer)" ]; }
idxy() { vt; vbox "$1" | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
# dtap <x> <y>: a real double-tap through the emulator's own touch screen. Two `input tap`s are two Java starts and came too
# far apart (0 of 6 reached the app, run 51098488718); a sendevent per value is a process each; and the emulator has a touch
# screen per possible display, most of which Android drops ("no associated display id", run 51121306840). So: one write per
# tap, and the screens are tried in turn (dtap_next) until the app is seen to react; the choice is kept in /tmp/dtap_dev.
dtap_next() {
    local n; [ -s /tmp/dtap_all ] || return 1
    n=$(awk -v c="$(cat /tmp/dtap_dev)" '{a[NR]=$1} $1==c {k=NR} END {print a[k % NR + 1]}' /tmp/dtap_all)
    echo "$n" > /tmp/dtap_dev; echo "dtap: now $n"
}
dtap() {
    local d sw sh
    if [ ! -s /tmp/dtap_all ]; then
        adb shell getevent -pl 2>/dev/null | tr -d '\r' > /tmp/dtap_list
        cp /tmp/dtap_list "$OUT/getevent_devices.txt"
        awk '/^add device/ {d=$4} /ABS_MT_POSITION_X/ {print d}' /tmp/dtap_list | sort -u -V > /tmp/dtap_all
        [ -s /tmp/dtap_all ] || { echo "dtap: no touch screen"; return 1; }
        head -1 /tmp/dtap_all > /tmp/dtap_dev
        echo "dtap: screens $(tr '\n' ' ' < /tmp/dtap_all)"
    fi
    d=$(cat /tmp/dtap_dev)
    sw=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*: \([0-9]*\)x.*/\1/'); sh=$(adb shell wm size | tr -d '\r' | tail -1 | sed 's/.*x\([0-9]*\)$/\1/')
    python3 - /tmp/dtap_list "$d" "$1" "$2" "$sw" "$sh" <<'PY' || return 1
import re, struct, sys
f, dev, x, y, sw, sh = sys.argv[1], sys.argv[2], *map(int, sys.argv[3:])
block = next(b for b in open(f).read().split("add device")[1:] if b.split("\n")[0].split()[-1] == dev)
top = lambda n: int((re.search(n + r"\b.*?max (\d+)", block) or [0, 0])[1])
ev = lambda t, c, v: struct.pack("<qqHHi", 0, 0, t, c, v)      # a 64-bit input_event; the kernel stamps the time
down = ev(3, 47, 0) + ev(3, 57, 91) + ev(3, 53, x * top("ABS_MT_POSITION_X") // sw) + ev(3, 54, y * top("ABS_MT_POSITION_Y") // sh)
if top("ABS_MT_TOUCH_MAJOR"): down += ev(3, 48, max(1, top("ABS_MT_TOUCH_MAJOR") // 8))
if top("ABS_MT_PRESSURE"): down += ev(3, 58, top("ABS_MT_PRESSURE") // 2 + 1)      # no pressure is a hover
open("/tmp/dtap_down.bin", "wb").write(down + ev(1, 330, 1) + ev(0, 0, 0))
open("/tmp/dtap_up.bin", "wb").write(ev(3, 47, 0) + ev(3, 57, -1) + ev(1, 330, 0) + ev(0, 0, 0))
PY
    adb push /tmp/dtap_down.bin /data/local/tmp/dtap_down.bin >/dev/null; adb push /tmp/dtap_up.bin /data/local/tmp/dtap_up.bin >/dev/null
    adb shell "cd /data/local/tmp; cat dtap_down.bin > $d; sleep 0.04; cat dtap_up.bin > $d; sleep 0.08; cat dtap_down.bin > $d; sleep 0.04; cat dtap_up.bin > $d"
}
# open_drawer [x y]: the selected object's drawer, by a double-tap (at x y, else the picture's middle), else a hold there
open_drawer() {
    drawer_up && return 0
    local c="${1:-} ${2:-}"
    [ -n "${1:-}" ] || c=$(idxy player_container)
    [ -n "$c" ] || return 1
    dtap $c; settle 5
    drawer_up && return 0
    set -- $c; hold "$1" "$2" 1100; settle 4
    drawer_up
}
tab_xy() {
    python3 - /tmp/ui.xml "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
for n in uia.nodes(sys.argv[1]):
    if n["desc"] == sys.argv[3] and n["click"] and n["cy"] < 400 and n["b"][2] <= 1080 and n["b"][0] >= 0:
        print(n["cx"], n["cy"]); break
PY
}
# move_tab: tap the drawer's Move tab, swiping the tab strip along until it shows
move_tab() { open_tab Move; }
# open_tab <description>: the same for any drawer tab
open_tab() {
    local i xy
    for i in 1 2 3 4 5; do
        dump; xy=$(tab_xy "$1")
        [ -n "$xy" ] && { tap $xy; settle 2; return 0; }
        xy=$(python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
tabs = [n for n in uia.nodes(sys.argv[1]) if n["click"] and n["desc"] and n["cy"] < 400]
if len(tabs) >= 2:
    a, b = tabs[-1], tabs[0]
    print(a["cx"], a["cy"], b["cx"], a["cy"])
PY
)
        [ -n "$xy" ] || break
        set -- $xy; swipe "$1" "$2" "$3" "$4" 500; settle 2
    done
    return 1
}
# tool_xy <id>: where a bottom tool is, swiping the tool bar until it is whole. The bar lies under the system bar that a screen
# dump brings up (its nodes are cut at 2125 of 2220 and its labels report no box at all: a "=Split" tap went to 0,0), so
# only x is taken from the dump.
tool_xy() {
    local i x
    for i in 1 2 3 4 5 6; do
        dump; x=$(python3 - /tmp/ui.xml "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[2])
import uia
for n in uia.nodes(sys.argv[1]):
    if n["rid"].endswith("/" + sys.argv[3]) or n["rid"] == sys.argv[3]:
        if n["b"][2] - n["b"][0] >= 90 and n["b"][0] >= 0 and n["b"][2] <= 1080: print(n["cx"])
        break
PY
)
        [ -n "$x" ] && { echo "$x 2150"; return 0; }
        adb shell input swipe 900 2150 420 2150 500; settle 2
    done
    return 1
}
# (and that bar stays up for some seconds and takes the tap itself: wait it out)
tool_tap() { local xy; xy=$(tool_xy "$1") || return 1; echo "tool $1 at $xy"; sleep 6; tap $xy; }
# wake_picture: the emulator draws in software. While a title's or visualiser's drawer bakes its preview tiles (13-59 s each
# there) every window's next buffer times out ("dequeueBuffer failed, error = -110", the status bar's too) and the editor's
# picture then stays as it was, though the app goes on (run 51073233757). So: wait until no tile was made for 75 s (at most
# 14 min), then Home and back, which gives the editor a new surface; the drawer and its tab stay open.
wake_picture() {
    local n last=-1 quiet=0 i
    for i in $(seq 1 80); do
        n=$(adb logcat -d | grep -cE "preview .* made in")
        if [ "$n" = "$last" ]; then quiet=$((quiet + 10)); else quiet=0; last=$n; fi
        [ $quiet -ge 75 ] && break
        sleep 10
    done
    echo "wake_picture: $n tiles made, quiet for $quiet s"
    adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
    key KEYCODE_HOME; settle 3
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" -f 0x20000 >/dev/null; settle 6
}
# press <needle> <label>: a button by its description; a picture once its toast is up
press() { tap_seen "$1" >/dev/null 2>&1 || { say "FAIL no button '$1'"; return 1; }; settle 1; shot "$2"; settle 4; }
# jq-like read of the saved project: field <python expression on p (the project)>
field() { pj > /tmp/pj.json; python3 -c "import json; p = json.load(open('/tmp/pj.json')); tl = p['timeline']; print($1)" 2>/dev/null; }

# share <png> <colour: red|any> : the share (per thousand) of the picture box's pixels that are strongly red
share_red() {
    ffmpeg -v error -i "$1" -vf "crop=$((PX1 - PX0)):$((PY1 - PY0)):$PX0:$PY0,scale=160:-1" -f rawvideo -pix_fmt rgb24 -y /tmp/crop.rgb \
        && python3 -c "
d = open('/tmp/crop.rgb', 'rb').read(); n = len(d) // 3
print(sum(1 for i in range(0, len(d), 3) if d[i] > 180 and d[i + 1] < 70 and d[i + 2] < 70) * 1000 // max(1, n))"
}
# picture_box [w h]: the film's picture inside the player (a w:h film, default 16:9, fitted and centred): PX0 PY0 PX1 PY1, PX PY
picture_box() {
    local a="${1:-16}" b="${2:-9}" c0 c1 c2 c3
    vt; vbox player_container > /tmp/pbox; read -r c0 c1 c2 c3 < /tmp/pbox
    PX=$(( (c0 + c2) / 2 )); PY=$(( (c1 + c3) / 2 ))
    local w=$(( c2 - c0 )) h=$(( (c2 - c0) * b / a ))
    if [ "$h" -gt $(( c3 - c1 )) ]; then h=$(( c3 - c1 )); w=$(( h * a / b )); fi
    PX0=$(( PX - w / 2 )); PX1=$(( PX + w / 2 )); PY0=$(( PY - h / 2 )); PY1=$(( PY + h / 2 ))
}
# picture_seen <png>: where the film is really drawn in a screenshot. The drawer shifts the picture down without moving
# player_container's layout box (run 51054193998: box said 486, the film was drawn from 668). Needs picture_box first
# (for the width/height) and a testsrc2 film, whose second bar (a quarter of the way across... 1/6 to 2/6) is green.
picture_seen() {
    local h=$(( PY1 - PY0 )) x=$(( PX0 + (PX1 - PX0) * 25 / 100 )) top
    ffmpeg -v error -i "$1" -vf "crop=1:ih:$x:0" -f rawvideo -pix_fmt rgb24 -y /tmp/col.rgb || return 1
    top=$(python3 -c "
d = open('/tmp/col.rgb', 'rb').read()
g = [d[i + 1] > 150 and d[i] < 110 and d[i + 2] < 110 for i in range(0, len(d), 3)]
run = 0
for y, v in enumerate(g):
    run = run + 1 if v else 0
    if run == 120: print(y - 119); break")
    [ -n "$top" ] || return 1
    PY0=$top; PY1=$(( top + h )); PY=$(( top + h / 2 ))
}
# same_as_last: 1 when the newest two screenshots are byte-identical (the screen did not redraw)
same_as_last() { local a b; a=$(ls "$OUT"/*.png | sort | tail -1); b=$(ls "$OUT"/*.png | sort | tail -2 | head -1); [ "$a" != "$b" ] && cmp -s "$a" "$b"; }
