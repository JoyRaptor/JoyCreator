# The owner's SpriteLab report, 12-05: SpriteLab opens on Grid and slicing, and a number pill (cols, rows, any
# number) follows a real finger drag up, down, left and right, and keeps following after a pause with the finger down.
# Real touch events (input motionevent: DOWN, MOVEs, UP), read back from the pill's own text.
# Prints one RESULT line per check and "SPRITE_SCRUB: n passed, m failed" at the end (exit 1 when any failed).
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }

# ── into SpriteLab with a 4x4 sheet: a Studio project (the proven seed), then SpriteLab opened on it directly ──
seed_picture_project || echo "seed_picture_project stopped early"
make_test_png /tmp/TestSheet.4x4.sprite.png
adb push /tmp/TestSheet.4x4.sprite.png /sdcard/Download/TestSheet.4x4.sprite.png >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/TestSheet.4x4.sprite.png >/dev/null 2>&1
PID=$(adb shell ls -t /data/data/$PKG/files/faditor/projects 2>/dev/null | tr -d '\r' | head -1)
echo "project: ${PID:-none}"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity" --es sprite_editor_project_id "$PID" >/dev/null
settle 6; dump sheet_picker
if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "TestSheet" | grep -qv '^0$'; then
    tap_text "Show roots" >/dev/null 2>&1; settle 2
    tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
fi
tap_text "TestSheet" >/dev/null 2>&1; settle 10
shot spritelab_opens
dump opens
adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity"

# 1. Opens on Grid and slicing: the slice group's own pills are on screen without touching anything.
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "GRID & SLICING" | grep -qv '^0$' \
   || python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "=cols" | grep -qv '^0$'; then
    result "SpriteLab opens on Grid and slicing" 1
else
    result "SpriteLab opens on Grid and slicing" 0
    tap_text "Slice" >/dev/null 2>&1; settle 3; dump slice_tab
fi

# pill_value <key>: the number in the pill whose key label is exactly <key> (the node right after it)
pill_value() {
    dump
    python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
key = sys.argv[1]
try:
    nodes = list(ET.parse("/tmp/ui.xml").getroot().iter("node"))
except Exception:
    nodes = []
for i, n in enumerate(nodes):
    if n.get("text", "") == key and i + 1 < len(nodes):
        m = re.search(r"-?\d+(\.\d+)?", nodes[i + 1].get("text", ""))
        b = re.findall(r"\d+", n.get("bounds", ""))
        if m and len(b) == 4:
            x0, y0, x1, y1 = map(int, b)
            print(m.group(0), (x0 + x1) // 2, (y0 + y1) // 2)
            break
PY
}

# Which pill: cols (Slice); on a build that cannot reach Slice, the alignment x pill, so the drag checks still run.
KEY=cols
read -r V0 PX PY <<< "$(pill_value cols)"
if [ -z "${V0:-}" ]; then KEY=x; read -r V0 PX PY <<< "$(pill_value x)"; fi
echo "pill '$KEY' value ${V0:-?} at ${PX:-?},${PY:-?}"
if [ -z "${V0:-}" ]; then
    result "found a number pill to drag" 0
    echo "SPRITE_SCRUB: $PASSN passed, $FAILN failed"; exit 1
fi

# motion <dx> <dy> <moves> [pause-at-move pause-seconds]: one finger: down on the pill, <moves> moves of (dx,dy) px, up
HAS_MOTION=1
adb shell input motionevent CANCEL 1 1 2>&1 | grep -qi "unknown command" && HAS_MOTION=0
motion() {
    local dx=$1 dy=$2 n=$3 pause_at=${4:-0} pause_s=${5:-0} i x=$PX y=$PY
    adb shell input motionevent DOWN "$x" "$y"
    for i in $(seq 1 "$n"); do
        x=$((x + dx)); y=$((y + dy))
        adb shell input motionevent MOVE "$x" "$y"
        [ "$i" = "$pause_at" ] && sleep "$pause_s"
    done
    adb shell input motionevent UP "$x" "$y"
    settle 1
}
num() { pill_value "$KEY" | cut -d' ' -f1; }
gt() { python3 -c "import sys; sys.exit(0 if float('$1') > float('$2') else 1)"; }
lt() { python3 -c "import sys; sys.exit(0 if float('$1') < float('$2') else 1)"; }

if [ "$HAS_MOTION" = 0 ]; then echo "input motionevent missing on this emulator: cannot run the drag checks"; result "drag checks ran" 0
else
    # 2. Up: 8 moves of 20 px = 160 px, about 8 steps at 10 dp (density 315: 10 dp = 20 px).
    a=$(num); motion 0 -20 8; b=$(num); echo "up: $a -> $b"
    gt "$b" "$a" && result "drag UP raises $KEY ($a -> $b)" 1 || result "drag UP raises $KEY ($a -> $b)" 0
    # 3. Down lowers it again.
    a=$(num); motion 0 20 5; b=$(num); echo "down: $a -> $b"
    lt "$b" "$a" && result "drag DOWN lowers $KEY ($a -> $b)" 1 || result "drag DOWN lowers $KEY ($a -> $b)" 0
    # 4. Right raises.
    a=$(num); motion 20 0 6; b=$(num); echo "right: $a -> $b"
    gt "$b" "$a" && result "drag RIGHT raises $KEY ($a -> $b)" 1 || result "drag RIGHT raises $KEY ($a -> $b)" 0
    # 5. Left lowers.
    a=$(num); motion -20 0 4; b=$(num); echo "left: $a -> $b"
    lt "$b" "$a" && result "drag LEFT lowers $KEY ($a -> $b)" 1 || result "drag LEFT lowers $KEY ($a -> $b)" 0
    # 6. Right with the finger held still for 1.5 s halfway: the second half must still count. Measure the
    #    halfway value with a separate short drag first, so the check is "more after the pause than at it".
    a=$(num); motion 20 0 4; mid=$(num); echo "first half: $a -> $mid"
    motion 20 0 8 4 1.5; c=$(num); echo "with a pause: $mid -> $c"
    python3 -c "import sys; sys.exit(0 if float('$c') - float('$mid') >= 6 else 1)" \
        && result "a 1.5 s pause mid-drag keeps the finger (+$mid -> $c, wanted at least 6 more)" 1 \
        || result "a 1.5 s pause mid-drag keeps the finger ($mid -> $c, wanted at least 6 more)" 0
    shot after_drags
    # 7. The page did not scroll away under the drags: the pill is still where it was.
    read -r _v PX2 PY2 <<< "$(pill_value "$KEY")"
    [ "${PY2:-0}" = "$PY" ] && result "the panel did not scroll under the drags" 1 || result "the panel did not scroll under the drags (y $PY -> ${PY2:-gone})" 0
fi
adb logcat -d -t 400 | grep -E "FATAL|AndroidRuntime" | head -20
echo "SPRITE_SCRUB: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
