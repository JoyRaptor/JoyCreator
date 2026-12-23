# LF-b's neighbour, 12-23: an item made longer keeps its Dangle pins swinging through the added time. Emulator only.
. "$HERE_LIB/lib_owed.sh"
R="$OUT/result.txt"; res() { echo "$1" | tee -a "$R"; }
through_intro; settle 3
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
python3 - <<'PY'
import math, struct, wave, zlib
sr = 22050; w = wave.open("/tmp/a.wav", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
def amp(t): return 26000 if t < 3 else 0 if t < 6 else 5000
w.writeframes(b"".join(struct.pack("<h", int(amp(i / sr) * math.sin(i * .12))) for i in range(sr * 9))); w.close()
# a red head with a long striped tail to the right, on nothing
n = 600; rows = []
for y in range(n):
    r = bytearray([0])
    for x in range(n):
        if (x - 140) ** 2 + (y - 200) ** 2 < 90 ** 2: r += bytes([230, 60, 60, 255])
        elif 200 < x < 570 and abs(y - 200) < 26: r += bytes([60, 200, 90, 255] if (x // 40) % 2 else [240, 220, 60, 255])
        else: r += bytes(4)
    rows.append(bytes(r))
c = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open("/tmp/tail.png", "wb").write(b"\x89PNG\r\n\x1a\n" + c(b"IHDR", struct.pack(">IIBBBBB", n, n, 8, 6, 0, 0, 0)) + c(b"IDAT", zlib.compress(b"".join(rows))) + c(b"IEND", b""))
PY
adb push /tmp/a.wav /data/local/tmp/a.wav >/dev/null; adb push /tmp/tail.png /data/local/tmp/tail.png >/dev/null
adb shell chmod 644 /data/local/tmp/a.wav /data/local/tmp/tail.png

echo "######## 2: dangle"
seed_project TEST-tail "TEST tail" '{"clips":[],"rippleMode":"ripple","textOverlays":[{"id":"TEST-p1","text":"tail","colorInt":-1,"centerX":0.5,"centerY":0.6,"sizeFraction":0.6,"imageUri":"project://tail.png","imageAspect":1.0,"startMs":0,"endMs":3000,"puppet":{"pins":[{"n":"Head","t":"PIN","x":0.23,"y":0.33},{"n":"Tail 1","t":"DANGLE","x":0.5,"y":0.33},{"n":"Tail 2","t":"DANGLE","x":0.7,"y":0.33},{"n":"Tail 3","t":"DANGLE","x":0.92,"y":0.33}],"bones":[{"r":0,"p":1,"n":"a","l":0.27},{"r":1,"p":2,"n":"b","l":0.2},{"r":2,"p":3,"n":"c","l":0.22}]}}]}'
adb shell "run-as $PKG cp /data/local/tmp/tail.png files/faditor/projects/TEST-tail/tail.png"
adb logcat -c; open_studio TEST-tail; shot tail_open; listing tail_open 80
find_red() {   # the middle of the red head on the screen
    adb exec-out screencap -p > /tmp/s.png; ffmpeg -loglevel error -y -i /tmp/s.png -pix_fmt rgb24 -f rawvideo /tmp/s.raw
    python3 - <<'PY'
d = open("/tmp/s.raw", "rb").read(); W = 1080; xs = []; ys = []
for y in range(120, 1500, 6):
    for x in range(0, W, 6):
        i = (y * W + x) * 3
        if d[i] > 190 and d[i + 1] < 100 and d[i + 2] < 100: xs.append(x); ys.append(y)
xs.sort(); ys.sort()
print(xs[len(xs) // 2], ys[len(ys) // 2]) if len(xs) > 30 else print("")
PY
}
XY=$(find_red); echo "head at: $XY"
[ -n "$XY" ] || { res "FAIL 2 the picture is not on the screen"; XY="300 800"; }
hold $XY 1100; settle 4; shot tail_drawer; listing tail_drawer 60
tap_text "=Puppet" >/dev/null 2>&1 || tap 718 39; settle 3; shot tail_puppet; listing tail_puppet 60
tap_text "Grab tool" >/dev/null 2>&1; settle 1
XY=$(find_red); set -- $XY; echo "head at: $XY"
swipe "$1" "$2" $(( $1 + 160 )) $(( $2 + 200 )) 1200; settle 4; shot tail_dragged
adb logcat -d | grep -i "Puppet:" | tail -8
project_json TEST-tail > "$OUT/tail.json"
python3 - "$OUT/tail.json" <<'PY' | tee -a "$R"
import json, sys
def find(o):
    if isinstance(o, dict):
        if isinstance(o.get("keys"), list) and o["keys"] and isinstance(o["keys"][0], dict) and "h" in o["keys"][0]: yield o["keys"]
        for v in o.values(): yield from find(v)
    elif isinstance(o, list):
        for v in o: yield from find(v)
best = max(find(json.load(open(sys.argv[1], encoding="utf-8"))), key=len, default=[])
swing = [k for k in best if k.get("d")]
moved = len({json.dumps(k["h"][-2:]) for k in swing})
print("INFO 2 poses %d, written by the swing %d, places of the last pin %d; first: %s" % (len(best), len(swing), moved, json.dumps(best[:1])[:200]))
print(("PASS" if moved > 5 else "FAIL") + " 2 the tail's last pin moves through the swing")
PY
key 4; settle 3; shot tail_closed
edge() {   # the right end of the picture's bar: the last cyan on its row
    adb exec-out screencap -p > /tmp/s.png; ffmpeg -loglevel error -y -i /tmp/s.png -pix_fmt rgb24 -f rawvideo /tmp/s.raw
    python3 - <<'PY'
d = open("/tmp/s.raw", "rb").read(); W = 1080; y = 1894
xs = [x for x in range(300, W) if d[(y * W + x) * 3] < 90 and d[(y * W + x) * 3 + 1] > 170 and d[(y * W + x) * 3 + 2] > 200]
print(max(xs) if xs else "")
PY
}
X=$(edge); echo "bar ends at: $X"; [ -n "$X" ] || { res "FAIL 3 the picture's bar is not on the timeline"; X=717; }
adb logcat -c
swipe $(( X - 4 )) 1894 $(( X + 240 > 1070 ? 1070 : X + 240 )) 1894 1500; settle 5; shot longer
adb logcat -d | grep "Dangle:" | tail -4
project_json TEST-tail > "$OUT/longer.json"
python3 - "$OUT/longer.json" <<'PY' | tee -a "$R"
import json, sys
def items(o):
    if isinstance(o, dict):
        if o.get("id") == "TEST-p1" and "endMs" in o: yield o
        for v in o.values(): yield from items(v)
    elif isinstance(o, list):
        for v in o: yield from items(v)
def keys(o):
    if isinstance(o, dict):
        if isinstance(o.get("keys"), list) and o["keys"] and isinstance(o["keys"][0], dict) and "h" in o["keys"][0]: yield o["keys"]
        for v in o.values(): yield from keys(v)
    elif isinstance(o, list):
        for v in o: yield from keys(v)
it = next(items(json.load(open(sys.argv[1], encoding="utf-8"))))
swing = [k for k in max(keys(it), key=len, default=[]) if k.get("d")]
print("INFO 3 ends at", it["endMs"], "swing keys", len(swing), "last", json.dumps(swing[-1:])[:160])
last = max([k.get("t", k.get("ms", -1)) for k in swing], default=-1)
print(("PASS" if it["endMs"] > 3200 else "FAIL") + " 3 the picture was made longer")
print(("PASS" if last + 40 > it["endMs"] - it.get("startMs", 0) else "FAIL") + " 3 the swing reaches the new end (%s of %s)" % (last, it["endMs"]))
PY
tap_text "Undo" >/dev/null 2>&1; settle 3; shot undone
adb logcat -d -b crash > "$OUT/crash.txt"; grep -q "Process: $PKG" "$OUT/crash.txt" && res "FAIL the app closed" || res "PASS no crash"
! grep -q "^FAIL" "$R"
