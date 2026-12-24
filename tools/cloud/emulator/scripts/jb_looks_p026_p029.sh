# Wave 1 looks, JoyBrush (12-22): the parts of W1-P026/P026c/P027/P029 a phone-sized emulator can prove.
#  1. P027: a Studio picture's Paint tab -> JoyBrush (fitted on screen) -> Back to Studio: a new picture file in the same place
#     and size; one Undo puts the old file back.
#  2. P026/P026c: pin mode hides the room's own bars; pins; Open in Avatar Studio; Menu > Back to the drawing; the bars are back.
#  3. P029: six-fold symmetry with six kinds of brush; the report must say the asked brush was in hand. Pictures judged by eye.
. "$HERE_LIB/lib_owed.sh"
ID=TEST-p027-paint
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
wait_front() {   # <activity> [tries of 3 s]
    local i; for i in $(seq 1 "${2:-15}"); do front | grep -q "$1" && return 0; settle 3; done; return 1
}
pic() {   # the picture layer: file, centre x, centre y, size, how many pictures
    project_json "$ID" | python3 -c '
import json,sys
try: o=[x for x in json.load(sys.stdin)["timeline"]["textOverlays"] if x.get("imageUri")]
except Exception: o=[]
p=o[0] if o else {}
print(p.get("imageUri","none"), *("%.3f" % float(p.get(k,-1)) for k in ("centerX","centerY","sizeFraction")), len(o))'
}
joybot_row() {   # <row>: opens Joybot's menu and taps a row; slides the menu if needed
    local k
    has "New drawing" || tap_text "Joybot" >/dev/null; settle 3
    has "New drawing" || { tap_text "Joybot" >/dev/null; settle 3; }
    has "$1" || { tap_text "=Files" >/dev/null; settle 2; }   # the menu opens on the group used last
    for k in 1 2 3; do has "$1" && { tap_text "$1"; settle 3; return 0; }; swipe 540 1700 540 900 400; settle 2; done
    return 1
}

# a Joy Creator folder: the Avatar room keeps characters in it, and a fresh emulator has none
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"

echo "== 1. P027"
for f in TEST_p027_project.json TEST_p027_pic.png; do adb push "$HERE_LIB/assets/p027/$f" "/data/local/tmp/$f" >/dev/null; done
D=files/faditor/projects/$ID
adb shell "run-as $PKG mkdir -p $D && run-as $PKG cp /data/local/tmp/TEST_p027_project.json $D/project.json && run-as $PKG cp /data/local/tmp/TEST_p027_pic.png $D/TEST_p027_pic.png"
BEFORE=$(pic); echo "before: $BEFORE"
open_studio "$ID"; shot p027_studio
dump p027_studio
xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=IMG"); [ -n "$xy" ] || xy="650 1890"   # the bar is drawn, not a node: its place on a 1080x2220 screen
x=$(( ${xy%% *} + 150 )); y=${xy##* }; echo "picture bar at $x,$y"
tap $x $y; settle 2; hold $x $y 900; settle 3
shot p027_drawer
tap_text "=Paint" || fail "P027 no Paint tab on the picture's drawer"; settle 3
adb logcat -c
if tap_text "Paint in JoyBrush" && wait_front JoyBrushActivity; then
    settle 8; pass "P027 Paint in JoyBrush opened JoyBrush"; shot p027_joybrush
    adb logcat -d -s JoyBrushPage:I | grep "page " | tail -1
    adb shell input stylus swipe 300 1000 800 1250 700; settle 2
    adb shell input stylus swipe 300 1250 800 1000 700; settle 3
    shot p027_painted
    joybot_row "Export…" || fail "P027 no Export row"
    shot p027_export
    if tap_text "Back to Studio" && wait_front FaditorEditorActivity; then
        settle 8; shot p027_back; AFTER=$(pic); echo "after: $AFTER"
        if [ "${AFTER%% *}" != none ] && [ "${AFTER%% *}" != "${BEFORE%% *}" ]; then pass "P027 the picture is now the painting"; else fail "P027 the picture's file is '$AFTER'"; fi
        if [ "${AFTER#* }" = "${BEFORE#* }" ]; then pass "P027 same spot and size, still one picture"; else fail "P027 place moved: '$BEFORE' then '$AFTER'"; fi
        # the seeded picture is see-through between its stars: the painting must be too, not a block of paper over the video
        REL=${AFTER%% *}; REL=${REL#project://}
        adb exec-out run-as "$PKG" cat "$D/$REL" > "$OUT/p027_returned.png"
        python3 - "$OUT/p027_returned.png" <<'PY' && pass "P027 the painting is still see-through" || fail "P027 the painting came back as a solid block"
import struct, sys, zlib
b = open(sys.argv[1], "rb").read()
if b[:4] != b"\x89PNG": print("not a PNG:", b[:4]); sys.exit(1)
w, h, depth, kind = struct.unpack(">IIBB", b[16:26])
print("returned picture", w, h, "colour type", kind)
if kind != 6: sys.exit(1)
data, i = b"", 8
while i < len(b):
    n = struct.unpack(">I", b[i:i + 4])[0]
    if b[i + 4:i + 8] == b"IDAT": data += b[i + 8:i + 8 + n]
    i += 12 + n
row = zlib.decompress(data)[:5]   # the first row's filter byte, then its first pixel: no neighbours, so any filter leaves it as is
print("top-left pixel", list(row[1:5]))
sys.exit(0 if row[4] == 0 else 1)
PY
        tap_text "=Undo"; settle 5; UNDONE=$(pic); echo "after one undo: $UNDONE"; shot p027_undone
        if [ "$UNDONE" = "$BEFORE" ]; then pass "P027 one Undo puts the old picture back"; else fail "P027 after one Undo: '$UNDONE'"; fi
    else fail "P027 Back to Studio did not return to Studio: $(front)"; listing p027_noreturn 40; shot p027_noreturn; fi
else fail "P027 Paint in JoyBrush did not open JoyBrush: $(front)"; listing p027_nopaint 60; fi

echo "== 2. P026 / P026c"
open_room joybrush; wait_front JoyBrushActivity || fail "P026 JoyBrush did not open"
settle 5
if has "=Layers"; then echo "the room's Layers button shows before pin mode"; else fail "P026 set-up: no Layers button to look for"; fi
if joybot_row "Puppet pins"; then
    adb logcat -d -s JoyBrushPage:I | grep "page " | tail -1   # the same small picture, reopened: fitted, not in the corner
    shot p026_pins; listing p026_pins 60
    if has "Head"; then pass "P026c pin mode opened"; else fail "P026c no Head chip"; fi
    if has "=Layers"; then fail "P026 the room's bars are still there in pin mode"; else pass "P026 the room's bars are out of the way in pin mode"; fi
    tap_text "Head"; settle 1; tap 420 985; settle 2; tap_text "Hips"; settle 1; tap 420 1475; settle 2
    swipe 420 985 660 985 600; settle 2; shot p026_pinned
    swipe 1000 108 100 108 400; settle 2
    if tap_text "Make a character from this drawing" && wait_front AvatarRoomActivity 20; then
        pass "P026c Open in Avatar Studio landed in the Avatar room"; settle 5; shot p026_avatar
        tap_text "Menu: your characters"; settle 5; shot p026_avatarmenu
        for k in 1 2 3; do has "Back to the drawing" && break; swipe 540 1700 540 900 400; settle 2; done
        if tap_text "Back to the drawing" && wait_front JoyBrushActivity; then
            settle 5; shot p026_back; pass "P026 Back to the drawing returned to JoyBrush"
            if has "=Layers"; then pass "P026 the room's bars are back"; else fail "P026 the room's bars did not come back"; fi
        else fail "P026 no way back: $(front)"; listing p026_avatarmenu 60; fi
    else fail "P026c did not reach the Avatar room: $(front)"; shot p026_noavatar; adb logcat -d | grep -iE "puppet|avatar|AndroidRuntime" | tail -25; listing p026_chips 60; fi
else fail "P026c no Puppet pins row"; listing p026_menu 60; fi

echo "== 3. P029"
for c in ink:joybrush.ink:40 dashes:unibrush:dashes:40 sable:joybrush.sable:40 fill:fill:0 dry:unibrush:dry:40 foliage:unibrush:foliage:60; do
    name=${c%%:*}; rest=${c#*:}; size=${rest##*:}; brush=${rest%:*}
    extra=""; [ "$size" -gt 0 ] && extra="--ef jb_bench_size_px $size"
    adb shell am force-stop "$PKG"; settle 2; adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench scribble --es jb_bench_brushes "$brush" \
        --ei jb_bench_runs 1 $extra --ez jb_editable_lines false --ei jb_symmetry 6 --el jb_hold_ms 60000 --el jb_settle_ms 1000 >/dev/null
    held=""
    for i in $(seq 1 60); do adb logcat -d -s JoyBrushPerf:V | grep -q "hold [0-9]" && { held=1; break; }; sleep 2; done
    settle 40   # software drawing lags the pen by many seconds, and taper and dashes are put in at the lift
    if [ -n "$held" ]; then shot "p029_$name"; else fail "P029 $name never drew"; fi
    for i in $(seq 1 20); do adb logcat -d -s JoyBrushPerf:V | grep -q ": done" && break; sleep 2; done
    hand=$(adb logcat -d -s JoyBrushPerf:V | grep -o '"brushInHand":"[^"]*"' | tail -1); echo "$name $hand"
    case "$hand" in *'"as asked"') pass "P029 $name was the brush in hand";; *) fail "P029 $name brush in hand: ${hand:-not reported}";; esac
done
adb logcat -d | grep -E "FATAL EXCEPTION" | head -3
echo "script done"
