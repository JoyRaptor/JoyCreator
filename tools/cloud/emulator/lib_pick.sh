# Helpers for the UX-GRP walks (picking several things, the push tab, the pile). Sourced after lib_owed.sh.
# The seeded film is four flat colours, 3 s each, so a clip is found on the timeline by its colour; what an edit did
# is read from the saved project, never guessed from a picture.
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true

pick_assets() {
    python3 - <<'PY'
import struct, wave, zlib, math
def png(path, rgb, w=360, h=640):
    raw = (b"\0" + bytes(rgb) * w) * h
    def ch(t, d): c = t + d; return struct.pack(">I", len(d)) + c + struct.pack(">I", zlib.crc32(c) & 0xffffffff)
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + ch(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
                           + ch(b"IDAT", zlib.compress(raw)) + ch(b"IEND", b""))
for n, c in {"A": (200, 40, 40), "B": (40, 150, 60), "C": (40, 70, 200), "D": (210, 170, 30)}.items(): png(f"/tmp/pick_{n}.png", c)
w = wave.open("/tmp/pick_tone.wav", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
w.writeframes(b"".join(struct.pack("<h", int(9000 * math.sin(i * 0.17))) for i in range(16000 * 2))); w.close()
PY
    adb shell "run-as $PKG mkdir -p files/pick"
    local f
    for f in A.png B.png C.png D.png tone.wav; do
        adb push "/tmp/pick_$f" "/data/local/tmp/pick_$f" >/dev/null
        adb shell "chmod 644 /data/local/tmp/pick_$f; run-as $PKG cp /data/local/tmp/pick_$f files/pick/$f"
    done
}

# pick_timeline <extra titles> [pile]: the timeline JSON; two titles over B and C, a sound over C, plus N small titles
pick_timeline() {
    python3 - "$PKG" "${1:-0}" "${2:-}" <<'PY'
import json, sys
pkg, extra = sys.argv[1], int(sys.argv[2])
base = f"file:///data/data/{pkg}/files/pick/"
clips = [dict(id=f"TEST-{n}", sourceUri=base + n + ".png", imageClip=True, inPointMs=0, outPointMs=3000,
              sourceDurationMs=3600000, audioMuted=True, displayName=n) for n in "ABCD"]
def title(i, text, cy, start, end, lane, cx=0.5, size=0.09):
    return dict(id=f"TEST-{i}", text=text, colorInt=-1, centerX=cx, centerY=cy, sizeFraction=size, startMs=start, endMs=end, layerId=lane)
titles = [title("t2", "TWO", 0.3, 3500, 5500, "L1"), title("t3", "THREE", 0.6, 6500, 8500, "L1")]
if sys.argv[3] == "pile": titles.append(title("u1", "UNDER", 0.3, 3500, 5500, "L2"))
for i in range(extra):
    titles.append(title(f"x{i}", f"n{i}", 0.05 + 0.1 * (i % 9), 300 * i, 300 * i + 280, f"X{i % 6}", 0.1 + 0.2 * (i % 5), 0.04))
print(json.dumps(dict(clips=clips, rippleMode="ripple", textOverlays=titles, audioClips=[dict(id="TEST-s", sourceUri=base + "tone.wav",
    sourceDurationMs=2000, inPointMs=0, outPointMs=2000, offsetMs=6200)])))
PY
}

# state <project>: one line, the film in order (a gap as its length), then every other thing's start
state() {
    settle 2
    project_json "$1" > /tmp/state.json
    python3 - <<'PY'
import json
t = json.load(open("/tmp/state.json"))["timeline"]
film = [c["id"][-1] if c["id"].startswith("TEST") else " gap%d " % (c["outPointMs"] - c["inPointMs"]) for c in t["clips"]]
rest = [(o["id"][5:], o["startMs"]) for o in t.get("textOverlays", []) if o["id"][5:6] != "x"]
rest += [(a["id"][5:], a["offsetMs"]) for a in t.get("audioClips", [])]
print("".join(film), " ".join("%s=%d" % r for r in sorted(rest)))
PY
}

# places <project>: where the titles and the film clips sit on the picture
places() {
    settle 2
    project_json "$1" > /tmp/state.json
    python3 - <<'PY'
import json
t = json.load(open("/tmp/state.json"))["timeline"]
print(" ".join("%s=%.2f,%.2f" % (o["id"][5:], o["centerX"], o["centerY"]) for o in t["textOverlays"] if o["id"][5:6] != "x"),
      " ".join("%s:%s" % (c["id"][-1], {k: v for k, v in c.items() if k.lower().startswith("spine")}) for c in t["clips"]))
PY
}

# check <what> <got> <want>
check() { if [ "$2" = "$3" ]; then pass "$1: $2"; else fail "$1: got [$2] want [$3]"; fi; }

# find_film: reads the screen; sets FILM_Y and X_A .. X_D, the middle of each clip that shows
find_film() {
    adb exec-out screencap -p > /tmp/film.png
    python3 - "$TL" "$TT" "$TR" "$TB" > /tmp/film.env <<'PY'
import sys
from PIL import Image
l, t, r, b = map(int, sys.argv[1:5])
im = Image.open("/tmp/film.png").convert("RGB")
px = im.load()
want = {"A": (200, 40, 40), "B": (40, 150, 60), "C": (40, 70, 200), "D": (210, 170, 30)}
near = lambda p, q: all(abs(a - c) < 20 for a, c in zip(p, q))
# as the timeline draws them: darkened when not selected, a wash of cyan when selected
mix = lambda c, o, a: tuple(x * (255 - a) / 255 + y * a / 255 for x, y in zip(c, o))
seen = {n: (c, mix(c, (0, 0, 0), 0x30), mix(c, (0x22, 0xd3, 0xee), 0x33)) for n, c in want.items()}
rows = {}
for y in range(t, min(b, im.height), 6):
    hit = {}
    for n, looks in seen.items():
        xs = [x for x in range(l, min(r, im.width), 4) if any(near(px[x, y], c) for c in looks)]
        if len(xs) > 12: hit[n] = (min(xs), max(xs) + 4)
    if hit: rows[y] = hit
if not rows:
    print("FILM_Y=; echo 'no film found'")
else:
    top = max(len(h) for h in rows.values())
    good = [y for y, h in rows.items() if len(h) == top]
    y = good[len(good) // 2]
    print("FILM_Y=%d" % y)
    for n, (a, z) in rows[y].items(): print("X_%s=%d; L_%s=%d; R_%s=%d" % (n, (a + z) // 2, n, a, n, z))
    print("echo 'film y=%d %s'" % (y, " ".join("%s:%d-%d" % (n, a, z) for n, (a, z) in sorted(rows[y].items(), key=lambda q: q[1]))))
PY
    . /tmp/film.env
}
studio_front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q FaditorEditorActivity; }
# scrub <px>: a drag along the ruler that stops before it lifts, so the timeline does not glide on
scrub() {
    local y=$((TT + 62)) x=$((TR - 160))
    adb shell "input motionevent DOWN $x $y; input motionevent MOVE $((x - $1 / 2)) $y; input motionevent MOVE $((x - $1)) $y; input motionevent MOVE $((x - $1)) $y; input motionevent UP $((x - $1)) $y"
    settle 3
}
# park <project>: Studio open with the playhead at 4.5 s, over the middle of B (50 dp a second at 315 dpi)
park() {
    open_studio "$1"; timeline_box
    [ -n "$TT" ] || { fail "Studio did not open"; shot not_open; exit 1; }
    scrub 443; find_film
    if [ -z "${FILM_Y:-}" ] || [ -z "${X_B:-}" ] || [ -z "${X_C:-}" ]; then fail "the film was not found on the timeline"; shot no_film; exit 1; fi
    [ "$X_B" -gt $(((TL + TR) / 2 - 40)) ] && [ "$X_B" -lt $(((TL + TR) / 2 + 40)) ] || echo "NOTE the playhead is not over the middle of B"
}
# back <project>: Back; if that left Studio, say so and return to the same place
back() { key 4; settle 2; studio_front || { echo "NOTE Back left Studio; opening it again"; park "$1"; }; }
timeline_box() { read -r TL TT TR TB <<< "$(bounds editor_timeline)"; echo "timeline: $TL $TT $TR $TB"; }
picked() { dump >/dev/null; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -oE "[0-9]+ picked|Tap things to pick them" | head -1; }
# mid_shot <name> <x1> <y1> <x2> <y2>: a slow drag with a picture taken while the finger is down
mid_shot() { adb shell input swipe "$2" "$3" "$4" "$5" 4000 & local job=$!; sleep 3; shot "$1"; wait $job; settle 2; }
no_crash() {
    adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
    if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt"; then fail "the app crashed"; grep -A12 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -30; exit 1; fi
    pass "no crash"
}
