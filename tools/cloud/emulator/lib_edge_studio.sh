# Studio edge hunt: helpers. Emulator only; every project and file here is made up.
. "$HERE_LIB/lib_owed.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
crashes() { adb logcat -d -b crash | grep -c "FATAL EXCEPTION"; }
C0=0
calm() {   # a crash or an "isn't responding" since the last call
    local n; n=$(crashes)
    if [ "$n" -gt "$C0" ]; then say "FAULT $1: CRASH"; adb logcat -d -b crash | grep -A14 "FATAL EXCEPTION" | tail -30 | tee "$OUT/crash_$n.txt"; fi
    C0=$n
    local a; a=$(adb logcat -d | grep -c "ANR in $PKG")
    [ "$a" -gt "${A0:-0}" ] && say "FAULT $1: not responding (ANR)"
    A0=$a
}
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -o "$PKG/[A-Za-z0-9_.]*" | sed 's/.*\.//'; }
in_studio() { [ "$(front)" = FaditorEditorActivity ]; }
# see <name>: picture, plus the controls a person could not make out (tappable, no words, no label) or that hang off the screen
see() {
    shot "$1"; dump "$1" >/dev/null
    echo "--- $1 (front: $(front))"
    python3 - /tmp/ui.xml "$HERE_LIB" <<'PY'
import sys
sys.path.insert(0, sys.argv[2]); import uia
ns = uia.nodes(sys.argv[1])
W = max([n["b"][2] for n in ns] or [1080]); W = 1080 if W >= 1080 else W
words = [n["text"] or n["desc"] for n in ns if n["text"] or n["desc"]]
print("  words:", " / ".join(w.replace("\n", " ")[:28] for w in words[:45]))
for n in ns:
    x0, y0, x1, y1 = n["b"]
    name = n["rid"].split("/")[-1]
    if n["click"] and not n["text"] and not n["desc"] and 0 < (x1 - x0) < 300 and 0 < (y1 - y0) < 300:
        inner = [m for m in ns if m is not n and (m["text"] or m["desc"]) and m["b"][0] >= x0 and m["b"][2] <= x1 and m["b"][1] >= y0 and m["b"][3] <= y1]
        if not inner: print("  unlabelled:", name, n["b"])
PY
}
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
M=/tmp/edge_m; mkdir -p $M
vid() {   # <name> <WxH> <seconds|one>
    local d="-t $3"; [ "$3" = one ] && d="-frames:v 1"
    ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=$2:rate=30" $d -c:v libx264 -preset ultrafast -pix_fmt yuv420p $M/$1.mp4
}
media() { vid wide 1280x720 4; vid one 640x360 one; vid big 3840x2160 2; vid tiny 64x64 3; vid tall 360x1280 3; vid strip 1280x240 3; }
# proj <id> <python expression giving the timeline dict>; c(name, ms, i) makes a clip
proj() {
    python3 - "$1" "$2" > /tmp/edge_p.json <<'PY'
import json, sys
def c(name, ms, i=0, **k):
    d = {"id": "TEST-c%d" % i, "sourceUri": "project://%s.mp4" % name, "inPointMs": 0, "outPointMs": ms, "sourceDurationMs": ms}
    d.update(k); return d
def t(i, text, y, **k):
    d = {"id": "TEST-t%d" % i, "text": text, "colorInt": -1, "centerX": 0.5, "centerY": y, "sizeFraction": 0.08, "startMs": 0, "endMs": 4000}
    d.update(k); return d
tl = {"clips": [], "rippleMode": "ripple", "textOverlays": []}
tl.update(eval(sys.argv[2]))
print(json.dumps({"schemaVersion": 7, "id": sys.argv[1], "name": sys.argv[1].replace("-", " "), "createdAt": 1796689329454,
    "lastModified": 1796689706543, "timeline": tl, "canvasPreset": "original",
    "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}, ensure_ascii=False))
PY
    local d="files/faditor/projects/$1" n
    adb shell "run-as $PKG mkdir -p $d"
    for n in $M/*.mp4; do n=$(basename "$n"); grep -q "project://$n" /tmp/edge_p.json || continue
        adb push "$M/$n" /data/local/tmp/$n >/dev/null; adb shell "run-as $PKG cp /data/local/tmp/$n $d/$n"; done
    adb push /tmp/edge_p.json /data/local/tmp/edge_p.json >/dev/null; adb shell chmod 644 /data/local/tmp/edge_p.json
    adb shell "run-as $PKG cp /data/local/tmp/edge_p.json $d/project.json"
}
# export from the open editor; says what came of it
export_now() {   # <name> [seconds to wait]
    tap_text btn_export >/dev/null 2>&1 || tap 953 47; settle 3; see "$1_export_sheet"
    tap_text "=Export" >/dev/null 2>&1 || tap_text "Export video" >/dev/null 2>&1 || tap_text "Start export" >/dev/null 2>&1
    local i; for i in $(seq 1 $(( ${2:-60} / 5 ))); do has "=Done" && break; settle 3; done
    see "$1_export_end"
}
