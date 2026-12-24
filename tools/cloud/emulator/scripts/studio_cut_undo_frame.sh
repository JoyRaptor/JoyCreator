# A paused film keeps its playhead's picture through a cut, Undo and Redo of it, and a delete and its Undo: never black,
# never another moment. The film's burned-in clock and frame number are in the picture. "now" is about a second after the
# tap, "later" once everything has settled: black for a moment and black for good are told apart.
. "$HERE_LIB/lib_edge_studio.sh"
pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
SIZE=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); W=${SIZE%x*}; H=${SIZE#*x}
# film <a> <b>: points that changed between two pictures, and how much of the second is black (of 100)
film() {
    python3 - "$OUT" "$1" "$2" "$W" "$H" <<'PY'
import glob, sys
from PIL import Image, ImageChops
wide = int(sys.argv[4]) > int(sys.argv[5])
def film(k):
    im = Image.open(sorted(glob.glob(sys.argv[1] + "/*_" + k + ".png"))[-1]).convert("RGB"); w, h = im.size
    return im.crop((int(w * .32), int(h * .06), int(w * .68), int(h * .5))) if wide else im.crop((0, int(h * .27), w, int(h * .52)))
a, b = film(sys.argv[2]), film(sys.argv[3])
d = sum(1 for p in ImageChops.difference(a, b).getdata() if max(p) > 48)
k = sum(1 for p in b.getdata() if max(p) < 24)
print(d, 100 * k // (b.width * b.height))
PY
}
park() { local i; for i in $(seq 1 "$1"); do swipe $((W * 7 / 10)) "$TY" $((W * 7 / 10 - $2)) "$TY" 1200; settle 2; done; settle 5; }
open_it() {
    open_studio "$1"; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done; settle 4
    in_studio || { say "FAIL $1 did not stay open"; return 1; }
    TY=$(bounds editor_timeline_view | awk '{print int(($2 + $4) / 2)}'); [ -n "$TY" ] || { say "FAIL $1: no timeline found"; return 1; }
}
# pieces: how many clips the saved project has, so that a button that was missed is not taken for one that works
pieces() { adb shell "run-as $PKG cat files/faditor/projects/$1/project.json" | tr -d '\r' > /tmp/pieces.json; python3 -c 'import json; print(len(json.load(open("/tmp/pieces.json"))["timeline"]["clips"]))' 2>/dev/null; }
# step <tag> <what> <button> <other picture allowed: 1 = only black is wrong> <clips there should be after it>
step() {
    tap_text "$3" || { say "FAIL $2: its button was not found"; return; }
    sleep 1; shot "${1}_now"; settle 8; shot "${1}_later"
    local have; have=$(pieces "${1%_*}"); [ "$have" = "$5" ] || { say "FAIL $2: $have clips in the project, not $5"; return; }
    local n l; n=$(film "$REF" "${1}_now"); l=$(film "$REF" "${1}_later")
    echo "  $1: now changed/black $n, later $l"
    set -- "$1" "$2" "$3" "${4:-0}" $n $l
    if [ "${8:-100}" -gt $((BLACK0 + 25)) ]; then say "FAIL $2: the picture stays black"
    elif [ "$4" = 0 ] && [ "${7:-99999}" -ge "${ALLOW:-500}" ]; then say "FAIL $2: another moment is shown ($7 points changed)"
    elif [ "${6:-100}" -gt $((BLACK0 + 25)) ]; then say "FAIL $2: black for a moment"
    else say "PASS $2"; fi
}
run() {   # <project> <name> <how many drags> <how far each>
    open_it "$1" || return; park "$3" "$4"; REF="$1_0"; shot "$REF"; set -- "$1" "$2" $(film "$REF" "$REF") "$(pieces "$1")"; BLACK0=$4
    [ "$BLACK0" -lt 60 ] || { say "FAIL $2: black before anything was done"; return; }
    step "$1_1cut" "$2, cut" tool_split 0 $(($5 + 1))
    step "$1_2undo" "$2, Undo the cut" btn_undo 0 $5
    step "$1_3redo" "$2, Redo the cut" btn_redo 0 $(($5 + 1))
    step "$1_4delete" "$2, delete the piece" tool_delete 1 $5
    step "$1_5undo" "$2, Undo the delete" btn_undo 0 $(($5 + 1))
    step "$1_6undo" "$2, Undo the cut again" btn_undo 0 $5
    calm "$2"; key KEYCODE_BACK; settle 3; adb shell am force-stop $PKG; settle 1
}
through_intro; settle 2
# a key picture every second, as phones write them
for s in testsrc2:long testsrc:other; do ffmpeg -loglevel error -y -f lavfi -i "${s%:*}=size=640x360:rate=30:duration=12" -g 30 -c:v libx264 -pix_fmt yuv420p $M/${s#*:}.mp4; done
proj TEST-one '{"clips":[c("long",12000)]}'
proj TEST-later '{"clips":[c("other",3000),c("long",12000,1),c("other",12000,2)]}'
proj TEST-fast '{"clips":[c("long",12000,speedMultiplier=2.0),c("other",9000,1)]}'
proj TEST-blend '{"clips":[c("long",12000),c("other",10000,1)],"clipsOverlapAtTransitions":True,"transitions":[{"type":"CROSS_DISSOLVE","durationMs":1000,"clipIndex":0}]}'
run TEST-one "one clip" 1 400
run TEST-later "the second of three clips" 2 400
ALLOW=60000   # either side of a cut is a neighbouring frame (34241 points on the phone, 49654 on the tablet; four frames off measured 85632)
run TEST-fast "a clip at 2x" 1 400
run TEST-blend "a film with a dissolve" 1 400
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
