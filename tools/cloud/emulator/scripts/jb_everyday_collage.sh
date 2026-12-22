# jb-everyday (12-17): the owner's collage job by real taps, start to finish, on one drawing.
# The Note 9 cannot be given a pen by adb (input stylus still arrives as a finger, and one finger pans once a pen has
# been seen), so the Select row, Bend, Adjust colour and a Liquify stroke are driven here, where fingers draw.
#   1 a drawing from a photo, then three pictures brought in at once (debug extras = the picker's answer)
#   2 a finger loop round a picture on another layer (green) selects nothing; round the current layer's (blue) it does
#   3 Bend: the net's middle dot dragged down bends the picture (its colour's centre moves down)
#   4 More > Adjust colour: the hue slider turns the picture's colour
#   5 the Smudge drawer's Push, one stroke across another picture moves its colour
#   6 Export as JPEG goes straight into the folder
. "$HERE_LIB/lib_app.sh"
# It exports, so the app gets a Joy Creator folder first, as a person's phone has (else Export opens the system save screen).
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1" | tee -a "$OUT/result.txt"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1" | tee -a "$OUT/result.txt"; }
say() { echo "$*" | tee -a "$OUT/result.txt"; }
FILES="/sdcard/Android/data/$PKG/files"
NEW="$PKG/cc.joycreator.joybrush.android.picture.NewDrawingActivity"
JB="$PKG/cc.joycreator.joybrush.android.JoyBrushActivity"

solid() {
    python3 - "$@" <<'PY'
import struct, sys, zlib
p, w, h, r, g, b = sys.argv[1], *map(int, sys.argv[2:])
row = b"\x00" + bytes([r, g, b]) * w
def chunk(t, d):
    c = struct.pack(">I", len(d)) + t + d
    return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(p, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(row * h)) + chunk(b"IEND", b""))
PY
}
# colour <png> r g b: "count cx cy minx miny maxx maxy" of pixels within 40 of the colour (every 2nd pixel)
cat > /tmp/colour.py <<'PY'
import struct, sys, zlib
data = open(sys.argv[1], "rb").read()
tr, tg, tb = map(int, sys.argv[2:5])
pos, idat = 8, b""
while pos < len(data):
    n, t = struct.unpack(">I4s", data[pos:pos + 8]); d = data[pos + 8:pos + 8 + n]
    if t == b"IHDR": w, h, depth, ctype = struct.unpack(">IIBB", d[:10])
    if t == b"IDAT": idat += d
    pos += 12 + n
bpp = {2: 3, 6: 4}[ctype]
raw = zlib.decompress(idat); stride = w * bpp
prev = bytearray(stride); count = sx = sy = 0; i = 0; mx = my = 10**9; Mx = My = -1
for y in range(h):
    f = raw[i]; line = bytearray(raw[i + 1:i + 1 + stride]); i += 1 + stride
    for x in range(stride):
        a = line[x - bpp] if x >= bpp else 0; b = prev[x]; c = prev[x - bpp] if x >= bpp else 0
        if f == 1: line[x] = (line[x] + a) & 255
        elif f == 2: line[x] = (line[x] + b) & 255
        elif f == 3: line[x] = (line[x] + (a + b) // 2) & 255
        elif f == 4:
            pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
            line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
    prev = line
    if y % 2: continue
    for x in range(0, w, 2):
        o = x * bpp
        if abs(line[o] - tr) < 40 and abs(line[o + 1] - tg) < 40 and abs(line[o + 2] - tb) < 40:
            count += 1; sx += x; sy += y; mx = min(mx, x); my = min(my, y); Mx = max(Mx, x); My = max(My, y)
print(count * 4, sx // max(count, 1), sy // max(count, 1), mx, my, Mx, My)
PY
colour() { python3 /tmp/colour.py "$@"; }
last_shot() { ls -1 "$OUT"/*.png | tail -1; }
motion_path() {   # motion_path x0 y0 x1 y1 ... : one finger along the points
    local first=1 cmd="" x y
    while [ $# -ge 2 ]; do
        x=$1; y=$2; shift 2
        if [ $first = 1 ]; then cmd="input motionevent DOWN $x $y"; first=0
        elif [ $# -lt 2 ]; then cmd="$cmd; input motionevent UP $x $y"
        else cmd="$cmd; input motionevent MOVE $x $y"; fi
    done
    adb shell "$cmd"
}
loop_pts() {      # loop_pts cx cy rx ry: 33 points round an ellipse
    python3 -c "import math,sys; cx,cy,rx,ry=map(int,sys.argv[1:]); print(' '.join(f'{int(cx+rx*math.cos(2*math.pi*k/32))} {int(cy+ry*math.sin(2*math.pi*k/32))}' for k in range(33)))" "$@"
}
line_pts() {      # line_pts x0 y0 x1 y1 n
    python3 -c "import sys; x0,y0,x1,y1,n=map(int,sys.argv[1:]); print(' '.join(f'{x0+(x1-x0)*k//n} {y0+(y1-y0)*k//n}' for k in range(n+1)))" "$@"
}
tap_ui() {        # tap_ui "needle": tap the first node matching (uia.py), return 1 if none
    dump; local xy; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1")
    [ -n "$xy" ] || return 1
    adb shell input tap $xy; return 0
}
has_ui() { dump; [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1")" != "0" ]; }

adb shell input motionevent CANCEL 1 1 2>&1 | grep -qi "unknown command" && { bad "input motionevent is missing on this image"; exit 1; }
solid /tmp/photo.png 1600 1200 255 140 0
solid /tmp/red.png 1200 900 220 20 20
solid /tmp/green.png 1200 900 20 200 20
solid /tmp/blue.png 1200 900 20 40 220
adb shell mkdir -p "$FILES"
for f in photo red green blue; do adb push /tmp/$f.png "$FILES/$f.png" >/dev/null; done

# ---- 1
adb shell am force-stop "$PKG"; settle 2; adb logcat -c
adb shell am start -n "$NEW" --es jb_test_picture photo.png >/dev/null
for i in $(seq 1 30); do settle 1; adb logcat -d | grep -q "JoyBrushPage" && break; done
settle 3
adb shell am force-stop "$PKG"; settle 2; adb logcat -c
adb shell am start -n "$JB" --es jb_test_import "red.png,green.png,blue.png" >/dev/null
for i in $(seq 1 40); do settle 1; adb logcat -d | grep -q "placed 3 of 3 pictures" && break; done
settle 4
shot 10_three_in
if adb logcat -d | grep -q "placed 3 of 3 pictures"; then ok "three pictures in, one layer each"; else bad "three pictures were not placed"; fi
if has_ui "More actions"; then say "INFO the last-placed picture shows its box (More) straight after bringing in"; else say "INFO no More button straight after bringing in (the last picture is not shown selected)"; fi
# The placed picture is selected, which fades the others: put it down before reading where each picture is.
tap 540 300; settle 2; shot 10b_put_down
read gn gx gy gx0 gy0 gx1 gy1 <<< "$(colour "$(last_shot)" 20 200 20)"
read rn rx ry rx0 ry0 rx1 ry1 <<< "$(colour "$(last_shot)" 220 20 20)"
read un ux uy ux0 uy0 ux1 uy1 <<< "$(colour "$(last_shot)" 20 40 220)"
say "INFO blue (last placed, current layer) $un px at $ux,$uy [$ux0,$uy0 - $ux1,$uy1]"
say "INFO green $gn px at $gx,$gy [$gx0,$gy0 - $gx1,$gy1]; red $rn px at $rx,$ry"

# Bend is in the selection's More menu (12-22); More is there only while something is selected.
selected() { has_ui "More actions"; }
bend() { tap_ui "More actions" && settle 2 && tap_ui "=$1"; }

# ---- 2 a loop round the green picture
pts=$(loop_pts "$gx" "$gy" $(( (gx1 - gx0) * 6 / 10 + 20 )) $(( (gy1 - gy0) * 6 / 10 + 20 )))
motion_path $pts
settle 3
shot 11_loop
if selected; then say "INFO a loop round the green picture (another layer) selected it"; else say "INFO a loop round the green picture (another layer) selected nothing"; fi
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/11_words.txt"
tap 540 300; settle 2
motion_path $(loop_pts "$ux" "$uy" $(( (ux1 - ux0) * 6 / 10 + 20 )) $(( (uy1 - uy0) * 6 / 10 + 20 )))
settle 3
shot 11b_loop_blue
if selected; then ok "a finger loop round the blue picture (current layer) selects it (More shows)"; else bad "no More button after a loop round the blue picture (current layer)"; fi
gn=$un; gx=$ux; gy=$uy; gx0=$ux0; gy0=$uy0; gx1=$ux1; gy1=$uy1   # Bend and Adjust colour work on blue from here

# ---- 3 Bend
if bend "Bend"; then
    settle 2; shot 12_bend_net
    motion_path $(line_pts "$gx" "$gy" "$gx" $((gy + 160)) 12)
    settle 3; shot 13_bent
    read bn bx by bx0 by0 bx1 by1 <<< "$(colour "$(last_shot)" 20 40 220)"
    say "INFO blue after the bend: $bn px, centre $bx,$by (was $gx,$gy), bottom $by1 (was $gy1)"
    if [ "$by" -gt $((gy + 20)) ] || [ "$by1" -gt $((gy1 + 20)) ]; then ok "Bend: dragging the middle dot bent the picture down"; else bad "Bend: the picture did not move down"; fi
    if adb logcat -d | grep -qi "can't bend"; then bad "Bend refused (logcat)"; fi
    bend "Bend: on" >/dev/null || bad "could not turn Bend off again"; settle 2
else bad "could not tap Bend"; fi

# ---- 4 Adjust colour
read g2 _ <<< "$(colour "$(last_shot)" 20 40 220)"
if tap_ui "More actions" && settle 2 && tap_ui "Adjust colour"; then
    settle 3; shot 14_adjust
    dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/14_words.txt"
    hxy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Hue:" 1)   # the first is the label above the slider
    if [ -n "$hxy" ]; then
        set -- $hxy; motion_path $(line_pts "$1" "$2" $(( $1 + 260 )) "$2" 10); settle 3; shot 15_hue
        read g3 _ <<< "$(colour "$(last_shot)" 20 40 220)"
        say "INFO blue px before / after the hue drag: $g2 / $g3"
        if [ "$g3" -lt $((g2 / 3)) ]; then ok "Adjust colour: the hue slider turned the picture away from blue"; else bad "Adjust colour: the picture stayed blue"; fi
    else bad "no Hue slider"; fi
    tap_ui "=Done" >/dev/null || key KEYCODE_BACK; settle 2
else bad "no Adjust colour under More actions"; fi
tap_ui "=Done" >/dev/null; settle 2
tap 130 52; settle 3   # Undo the hue change, so the Push check can find the blue again
shot 16_after_adjust

# ---- 5 Liquify Push across the current layer's picture (what Adjust colour left of it: read the screen's other colour)
read rn rx ry rx0 ry0 rx1 ry1 <<< "$(colour "$(last_shot)" 20 40 220)"
if [ "$rn" -lt 20000 ]; then say "INFO blue gone after the hue change; the Push check uses the red picture's layer only if it is current"; fi
tap_ui "Smudge" >/dev/null; settle 2; tap_ui "Smudge" >/dev/null; settle 3
shot 17_smudge_drawer
dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/17_words.txt"
if tap_ui "=Push"; then
    settle 3
    shot 18_push_in_hand
    motion_path $(line_pts $((rx0 + 20)) "$ry" $((rx1 + 120)) "$ry" 16)
    settle 3; shot 19_pushed
    read pn px py px0 py0 px1 py1 <<< "$(colour "$(last_shot)" 20 40 220)"
    say "INFO blue before / after the Push stroke: $rn px right edge $rx1 / $pn px right edge $px1"
    if [ "$px1" -gt $((rx1 + 15)) ] || [ "$px" -gt $((rx + 15)) ] || [ "$pn" -gt $((rn + 400)) ]; then ok "Liquify Push dragged the picture's colour along the stroke"; else bad "the Push stroke did not move the picture"; fi
    if adb logcat -d | grep -E "JoyBrush" | grep -qiE "refus|half-float|can't liquify"; then say "INFO a liquify refusal line in logcat"; fi
else bad "no Push in the Smudge drawer"; fi

# ---- 6 Export as JPEG
adb logcat -c
tap_ui "Joybot" >/dev/null; settle 3; tap_ui "Files:" >/dev/null || tap_ui "=Files" >/dev/null; settle 2
tap_ui "=Export…" >/dev/null || tap_ui "Export" >/dev/null; settle 2
tap_ui "Export as JPEG" >/dev/null; settle 10
shot 20_export
if adb logcat -d | grep -q "exported into the folder: "; then ok "Export as JPEG went into the folder: $(adb logcat -d | grep -o 'exported into the folder: .*' | head -1)"; else bad "no folder export"; fi
if adb logcat -d | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then bad "a crash (logcat)"; else ok "no crash"; fi
echo "jb_everyday_collage: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
