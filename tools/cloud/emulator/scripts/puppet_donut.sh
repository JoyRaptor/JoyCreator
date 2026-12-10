# ANI-c (finish ledger C5 holes, C6 slivers): a ring-shaped picture with one thin arm, rigged as a puppet with the
# Mesh view on. C5: the hole must show NO triangles across it (PuppetTriangulator.bridgeHoles). C6: the thin arm's
# triangles should be even, not slivers (improveByFlipping). The checks are by eye on the screenshots, plus a pixel
# test: the middle of the hole must stay dark with the mesh on (a mesh across the hole draws bright lines there).
# Prints RESULT lines and "PUPPET_DONUT: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }

# A ring (outer 0.30, inner 0.14 of the size) with a thin arm (14 px wide) hanging down to the bottom edge (Studio fills a
# portrait frame with the square picture, so the sides are cropped: the arm hangs down to stay in sight).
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
        ring = n * 0.14 < r < n * 0.30
        arm = y > n / 2 + n * 0.28 and abs(dx) < 7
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

# The picture: on the 1080x2220 phone the square picture fills the frame's width at about 1.8x, centred near (540,880)
# (seen in run 48444009930). Ring radius ~ 277 px outer, ~ 129 inner on screen; the arm runs from y ~ 1137 to ~ 1340.
CX=540; CY=880; HALF=460
# The drawer grows over the picture once a pin is chosen: "Let taps pass through" sends taps to the picture under it.
tap_text "Let taps pass through" >/dev/null 2>&1; settle 1
tap_text "Pin tool" >/dev/null 2>&1 || tap 275 140; settle 1
tap 337 880; settle 2      # left side of the ring
tap 743 880; settle 2      # right side of the ring
tap 540 1300; settle 2     # the bottom of the thin arm
shot pins
dump pins
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40
tap_text "Let taps pass through" >/dev/null 2>&1; settle 1

# The Mesh switch is on the drawer's CHARACTER tab (PuppetDrawerTabs: Show Pins / Bones / Mesh); slide the drawer to it.
tap_text "=CHARACTER" >/dev/null 2>&1 || tap_text "=Character" >/dev/null 2>&1; settle 2
on=0
for i in 1 2 3 4 5 6; do
    dump mesh_find
    if has "=Mesh"; then tap_text "=Mesh" >/dev/null 2>&1; on=1; settle 3; break; fi
    swipe 540 1000 540 450 500; settle 2
done
result "found the Mesh view switch" $on
shot mesh_on_drawer
dump mesh_on
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
# get the drawer off the picture: drag its handle up (the short bar under the panel), then close the drawer as a last try
xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Drag to resize the drawer")
echo "drawer handle: ${xy:-not named}"
swipe 540 1155 540 260 700; settle 3
shot mesh_on
# bend it: drag the right pin up a little so the ring and arm deform
tap_text "Grab tool" >/dev/null 2>&1; settle 1
swipe 743 880 800 760 1500; settle 3
shot mesh_bent

# pixel test: inside the hole the frame is black; mesh lines drawn across the hole would put bright pixels there.
python3 - "$(ls "$OUT"/*_mesh_on.png | tail -1)" "$CX" "$CY" <<'PY' > /tmp/donut_px.txt 2>&1 || true
import sys, zlib, struct
def load(p):
    d = open(p, "rb").read()
    w, h = struct.unpack(">II", d[16:24]); ct = d[25]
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
w, h, bpp, A = load(sys.argv[1])
cx, cy = int(sys.argv[2]), int(sys.argv[3])
def bright(x0, y0, r):
    n = k = 0
    for y in range(y0 - r, y0 + r):
        for x in range(x0 - r, x0 + r):
            i = (y * w + x) * bpp
            n += 1
            if max(A[i], A[i+1], A[i+2]) > 90: k += 1
    return k, n
# the drawer's see-through sliders and labels cross the hole's top half (y 820-930); sample the clear band under them
k, n = bright(cx, cy + 90, 30)     # x 510-570, y 940-1000: inside the hole (its bottom edge is ~ 1020)
print("hole bright pixels: %d of %d" % (k, n))
PY
cat /tmp/donut_px.txt
K=$(grep -o "pixels: [0-9]*" /tmp/donut_px.txt | grep -o "[0-9]*$")
if [ -n "$K" ] && [ "$on" = 1 ]; then
    ok=$(python3 -c "print(1 if int('$K') < 20 else 0)")
    result "C5: no mesh lines across the hole ($K bright pixels in the hole's middle)" "$ok"
else
    result "C5: pixel test could not run" 0
fi
echo "LOOK mesh_on.png / mesh_bent.png: the thin arm's triangles (C6) and the empty hole (C5)"
echo "PUPPET_DONUT: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
