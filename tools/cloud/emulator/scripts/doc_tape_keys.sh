# DOC-1t: a Studio document's Scroll / Zoom / Aspect keys show as diamonds on its timeline bar, drag in time like any
# object's keys, and one Undo puts a dragged key back. A blank audio project gets a document (Add > Document, as
# doc_studio.sh); the project is reopened once as it is (before.png), then with a Scroll key at 1.5 s and a Zoom key at
# 3 s written into its saved document (after.png). New green (Studio GO) marks on the timeline = the diamonds. Then the
# 1.5 s diamond is dragged right: the saved Scroll key must move later and the Zoom key stay; Undo must bring it back.
# Prints CHECK lines and "DOC_TAPE: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
CHECKS=0; FAILS=0
check() { CHECKS=$((CHECKS+1)); if [ "$2" = 1 ]; then echo "CHECK $1: PASS ${3:-}"; else FAILS=$((FAILS+1)); echo "CHECK $1: FAIL ${3:-}"; fi; }
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
{ printf '# Tape keys test\n\n'; for s in 1 2 3 4 5 6; do printf '## Part %s\n\nA line to read, and then another line to read.\n\n' "$s"; done; } > /tmp/zzDOCTAPE.md
adb push /tmp/zzDOCTAPE.md "$F/zzDOCTAPE.md" >/dev/null

through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1 || echo "no Blank audio project"
settle 10
tap_text "=Add" >/dev/null 2>&1; settle 3
tap_text "=Document" >/dev/null 2>&1 || tap_text "Document" >/dev/null 2>&1; settle 6
tap_text "zzDOCTAPE" >/dev/null 2>&1; settle 6
key 4; settle 3
sleep 8   # the autosave

PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | tr -d '\r' | head -1)
echo "project: $PID"
P="files/faditor/projects/$PID/project.json"
adb exec-out run-as $PKG cat "$P" > /tmp/proj0.json
grep -q '"doc"' /tmp/proj0.json && check "the project holds a document" 1 || check "the project holds a document" 0 "(no \"doc\" in $P)"

reopen() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null
    settle 15
    for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
    settle 3
}
reopen
adb exec-out screencap -p > "$OUT/before.png"; shot doc_tape_before

# write the two keys into the saved document (item-local ms) and reopen
python3 - /tmp/proj0.json /tmp/proj1.json <<'PY'
import json, sys
p = json.load(open(sys.argv[1]))
n = 0
for o in p["timeline"].get("textOverlays", []):
    if "doc" in o:
        o["doc"]["keys"] = {"progress": [{"t": 1500, "v": 0.3, "e": "EASE_IN_OUT"}],
                            "zoom": [{"t": 3000, "v": 1.4, "e": "EASE_IN_OUT"}]}
        print("document overlay %s..%s ms" % (o.get("startMs"), o.get("endMs")))
        n += 1
json.dump(p, open(sys.argv[2], "w"))
print("documents keyed:", n)
PY
adb shell am force-stop "$PKG"; settle 2
adb push /tmp/proj1.json /data/local/tmp/doctape.json >/dev/null
adb shell chmod 644 /data/local/tmp/doctape.json
adb shell "run-as $PKG cp /data/local/tmp/doctape.json $P"
reopen
adb exec-out screencap -p > "$OUT/after.png"; shot doc_tape_after

cat > /tmp/png.py <<'PY'
import sys, zlib, struct
def load(path):
    data = open(path, "rb").read()
    pos, w, h, ctype, idat = 8, 0, 0, 0, b""
    while pos < len(data):
        ln, = struct.unpack(">I", data[pos:pos + 4]); typ = data[pos + 4:pos + 8]; body = data[pos + 8:pos + 8 + ln]; pos += 12 + ln
        if typ == b"IHDR": w, h, depth, ctype = struct.unpack(">IIBB", body[:10])
        elif typ == b"IDAT": idat += body
    raw = zlib.decompress(idat); bpp = 4 if ctype == 6 else 3; stride = w * bpp
    prev = bytearray(stride); i = 0; rows = []
    for y in range(h):
        f = raw[i]; line = bytearray(raw[i + 1:i + 1 + stride]); i += 1 + stride
        for x in range(stride):
            a = line[x - bpp] if x >= bpp else 0; b = prev[x]; c = prev[x - bpp] if x >= bpp else 0
            if f == 1: line[x] = (line[x] + a) & 255
            elif f == 2: line[x] = (line[x] + b) & 255
            elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
            elif f == 4:
                p = a + b - c; pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(line); prev = line
    return w, h, bpp, rows
def greens(path):
    # Studio GO 0x35F6BF (drawn at ~90% alpha over the tape): the lower half of the screen only (the timeline)
    w, h, bpp, rows = load(path)
    out = set()
    for y in range(h // 2, h - 120):
        line = rows[y]
        for x in range(w):
            r, g, b = line[x * bpp], line[x * bpp + 1], line[x * bpp + 2]
            if g > 190 and 150 < b < 230 and r < 110: out.add((x, y))
    return out
before, after = greens(sys.argv[1]), greens(sys.argv[2])
new = sorted(after - before)
print("green before %d, after %d, new %d" % (len(before), len(after), len(new)))
# cluster the new pixels by x (a diamond is ~8 px wide)
clusters = []
for x, y in new:
    for c in clusters:
        if abs(c["x"] - x) <= 12 and abs(c["y"] - y) <= 12:
            c["pts"].append((x, y)); c["x"] = sum(p[0] for p in c["pts"]) / len(c["pts"]); c["y"] = sum(p[1] for p in c["pts"]) / len(c["pts"]); break
    else:
        clusters.append({"x": x, "y": y, "pts": [(x, y)]})
clusters = [c for c in clusters if len(c["pts"]) >= 6]
clusters.sort(key=lambda c: c["x"])
for c in clusters: print("diamond at %d,%d (%d px)" % (c["x"], c["y"], len(c["pts"])))
print("DIAMONDS %d %s" % (len(clusters), " ".join("%d,%d" % (c["x"], c["y"]) for c in clusters)))
PY
python3 /tmp/png.py "$OUT/before.png" "$OUT/after.png" | tee /tmp/diamonds.txt
set -- $(grep '^DIAMONDS' /tmp/diamonds.txt)
ND=${2:-0}
check "two new diamonds on the document's bar (1.5 s and 3 s keys)" "$([ "$ND" -eq 2 ] && echo 1 || echo 0)" "($ND)"

saved_keys() {
    sleep 8
    adb exec-out run-as $PKG cat "$P" > /tmp/projk.json
    python3 - /tmp/projk.json <<'PY'
import json, sys
p = json.load(open(sys.argv[1]))
for o in p["timeline"].get("textOverlays", []):
    if "doc" in o:
        k = o["doc"].get("keys", {})
        print("KEYS %s %s" % (k.get("progress", [{}])[0].get("t"), k.get("zoom", [{}])[0].get("t")))
PY
}

if [ "$ND" -eq 2 ]; then
    X1=${3%,*}; Y1=${3#*,}; X2=${4%,*}
    echo "diamond 1 at $X1,$Y1; diamond 2 at $X2"
    # select the document first (a drag on a key works on the selected object only): its bar, left of the first key
    tap $((X1 - 40)) "$Y1"; settle 3
    shot doc_tape_selected
    adb shell input swipe "$X1" "$Y1" $(( X1 + (X2 - X1) / 2 )) "$Y1" 1200; settle 3
    shot doc_tape_dragged
    K=$(saved_keys | grep '^KEYS'); echo "after the drag: $K"
    set -- $K
    check "dragging the 1.5 s diamond moves the saved Scroll key later" "$([ -n "${2:-}" ] && [ "${2:-0}" != None ] && [ "$2" -gt 1600 ] && echo 1 || echo 0)" "(${2:-none} ms)"
    check "the Zoom key at 3 s stays" "$([ "${3:-}" = 3000 ] && echo 1 || echo 0)" "(${3:-none})"
    dump doc_tape_undo
    python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i undo | head -3
    tap_text "Undo" >/dev/null 2>&1; settle 3
    shot doc_tape_undone
    K=$(saved_keys | grep '^KEYS'); echo "after Undo: $K"
    set -- $K
    check "one Undo puts the Scroll key back at 1.5 s" "$([ "${2:-}" = 1500 ] && echo 1 || echo 0)" "(${2:-none})"
fi
crash=$(adb logcat -d -b crash | grep -c "com.fadcam")
check "no crash" "$([ "$crash" -eq 0 ] && echo 1 || echo 0)"
adb shell rm -f "$F/zzDOCTAPE.md" /data/local/tmp/doctape.json
echo "DOC_TAPE: $((CHECKS-FAILS)) passed, $FAILS failed"
echo "script done"
