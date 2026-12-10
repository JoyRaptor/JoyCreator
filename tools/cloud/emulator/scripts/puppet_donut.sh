# ANI-c (finish ledger C5 holes, C6 slivers): a ring-shaped picture with one thin arm, rigged as a puppet with the
# Mesh view on. C5: the hole must show NO triangles across it (PuppetTriangulator.bridgeHoles). C6: the thin arm's
# triangles should be even, not slivers (improveByFlipping). The checks are by eye on the screenshots, plus a pixel
# test: the hole's centre must look the same with the mesh on as with it off (a mesh across the hole draws lines there).
# Prints RESULT lines and "PUPPET_DONUT: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }

# A ring (outer 0.42, inner 0.20 of the size) with a thin arm (14 px tall) out to the right edge.
make_test_png() {
    python3 - "$1" <<'PY'
import struct, sys, zlib
n = 512
rows = []
for y in range(n):
    row = bytearray([0])
    for x in range(n):
        dx, dy = x - n / 2, y - n / 2
        r = (dx * dx + dy * dy) ** 0.5
        ring = n * 0.20 < r < n * 0.42
        arm = x > n / 2 + n * 0.40 and abs(dy) < 7
        a = 255 if (ring or arm) else 0
        row += bytes([int(80 + 150 * x / n), int(60 + 160 * y / n), 200, a])
    rows.append(bytes(row))
raw = b"".join(rows)
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", n, n, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")
open(sys.argv[1], "wb").write(png)
PY
}

seed_picture_project || { echo "seed failed"; result "seed a ring picture" 0; echo "PUPPET_DONUT: $PASSN passed, $FAILN failed"; exit 1; }
result "seed a ring picture" 1
hold 540 880 1100; settle 3
tap 718 39   # the drawer's person-icon tab is the Puppet tab (custom drawn, no text node)
settle 3
shot puppet_open
dump puppet_open
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80

# where the picture sits: the largest image-ish view, else the frame centre used by puppet_proof
read CX CY HALF <<EOF
$(python3 - /tmp/ui.xml <<'PY'
import re, sys
x = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
best = None
for m in re.finditer(r'class="([^"]+)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x):
    c, a, b, cc, d = m.group(1), *map(int, m.groups()[1:])
    if "Texture" in c or "Surface" in c or "Preview" in c:
        area = (cc - a) * (d - b)
        if best is None or area > best[0]:
            best = (area, (a + cc) // 2, (b + d) // 2, min(cc - a, d - b) // 2)
print(*(best[1:] if best else (540, 1000, 300)))
PY
)
EOF
echo "picture box centre $CX,$CY half $HALF"

# pins on the ring: left and right of the hole, a third one on the bottom of the ring
tap_text "Pin tool" >/dev/null 2>&1; settle 1
R=$((HALF * 30 / 100))
tap $((CX - R)) $CY; settle 2
tap $((CX + R)) $CY; settle 2
tap $CX $((CY + R)); settle 2
shot pins
dump pins
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80

# Mesh off picture (for the pixel test), then the Mesh view on (it may sit on another drawer tab: try the tabs by name)
shot mesh_off
on=0
for tab in "" "Rig" "Setup" "Set up" "Bones" "More"; do
    if [ -n "$tab" ]; then tap_text "=$tab" >/dev/null 2>&1; settle 2; fi
    if tap_text "=Mesh" >/dev/null 2>&1; then on=1; settle 3; break; fi
done
result "found the Mesh view switch" $on
shot mesh_on
dump mesh_on
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -80

# bend it: drag the right pin up a little so the ring and arm deform
swipe $((CX + R)) $CY $((CX + R)) $((CY - R / 2)) 1500; settle 3
shot mesh_bent

# pixel test: the hole's centre region, mesh off vs on (mesh lines across the hole would change it)
python3 - "$(ls "$OUT"/*_mesh_off.png | head -1)" "$(ls "$OUT"/*_mesh_on.png | head -1)" "$CX" "$CY" "$HALF" <<'PY' > /tmp/donut_px.txt 2>&1 || true
import sys, zlib, struct
def load(p):
    d = open(p, "rb").read()
    w, h = struct.unpack(">II", d[16:24]); bd, ct = d[24], d[25]
    i = 8; idat = b""
    while i < len(d):
        ln = struct.unpack(">I", d[i:i+4])[0]; t = d[i+4:i+8]
        if t == b"IDAT": idat += d[i+8:i+8+ln]
        i += 12 + ln
    raw = zlib.decompress(idat); bpp = 4 if ct == 6 else 3; st = w * bpp
    out = bytearray(); prev = bytearray(st); p = 0
    for y in range(h):
        f = raw[p]; p += 1; line = bytearray(raw[p:p+st]); p += st
        for x in range(st):
            a = line[x-bpp] if x >= bpp else 0; b = prev[x]; c = prev[x-bpp] if x >= bpp else 0
            if f == 1: line[x] = (line[x] + a) & 255
            elif f == 2: line[x] = (line[x] + b) & 255
            elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
            elif f == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        out += line; prev = line
    return w, h, bpp, out
w, h, bpp, A = load(sys.argv[1]); _, _, _, B = load(sys.argv[2])
cx, cy, half = int(sys.argv[3]), int(sys.argv[4]), int(sys.argv[5])
r = max(4, half * 10 // 100)   # well inside the hole (inner radius is 20% of the picture)
diff = n = 0
for y in range(cy - r, cy + r):
    for x in range(cx - r, cx + r):
        i = (y * w + x) * bpp
        diff += sum(abs(A[i+k] - B[i+k]) for k in range(3)) / 3; n += 1
print("hole centre mean difference mesh off vs on: %.2f over %d px" % (diff / max(n, 1), n))
PY
cat /tmp/donut_px.txt
D=$(grep -o "on: [0-9.]*" /tmp/donut_px.txt | grep -o "[0-9.]*$")
if [ -n "$D" ] && [ "$on" = 1 ]; then
    ok=$(python3 -c "print(1 if float('$D') < 3.0 else 0)")
    result "C5: no mesh lines across the hole (difference $D < 3)" "$ok"
else
    result "C5: pixel test could not run" 0
fi
echo "LOOK mesh_on.png / mesh_bent.png: the thin arm's triangles (C6) and the empty hole (C5)"
echo "PUPPET_DONUT: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
