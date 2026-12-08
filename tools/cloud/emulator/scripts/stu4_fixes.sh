# STU-4 fixes of 12-07, shown on the emulator (sourced by run.sh):
#  F1  split a clip at about 2.6 s, tap the left piece's right handle at the cut: the clock must keep the cut's time
#      (before the fix it read double, 00:05 for a cut at 2.6 s).
#  LF  a single frame saved from the SECOND piece (past the first item) must be the project's size, not 96x96.
# Every step leaves a picture and the clock text in the log.
. "$HERE_LIB/lib_app.sh"
A="$HERE_LIB/assets/sprite_fx"

clock() {   # clock <label>: the transport clock's text (the first mm:ss text on screen), from a fresh dump
    dump "$1"
    echo "CLOCK $1: $(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -o -E '^[0-9]{2}:[0-9]{2} ' | head -1)"
}

through_intro
adb shell am force-stop "$PKG"; settle 2
python3 - "$A/project.json" /tmp/cut_project.json <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
d["id"] = "emu-cut-0001"
d["name"] = "Cut tap"
tl = d["timeline"]
tl["spriteOverlays"] = []
json.dump(d, open(sys.argv[2], "w"))
PY
adb push /tmp/cut_project.json /data/local/tmp/cut_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/cut_sheet.png >/dev/null
P=files/faditor/projects/emu-cut-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/cut_project.json $P/project.json && run-as $PKG cp /data/local/tmp/cut_sheet.png $P/sheet.png"
launch_app; settle 10
tap_text "Got it" >/dev/null 2>&1; settle 2
tap_text "Cut tap" >/dev/null 2>&1 || { tap_text "Carry on" >/dev/null 2>&1; }
settle 12
shot cut_opened
clock cut_opened
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -40

# ── F1 ───────────────────────────────────────────────────────────────────────
# a slow drag on the ruler (no fling) moves the playhead about 2.6 s on a 1080-wide phone
swipe 800 1940 545 1940 2500; settle 2
shot cut_scrubbed
clock cut_scrubbed
tap 950 2150   # Split, in the clip tool row (emulator 12-07 layout: ruler y 1852, clip row y 1940)
settle 3
shot cut_split
clock cut_split
# the left piece's right handle sits just left of the playhead line (x 540) on the clip row
tap 530 1940; settle 3
shot cut_handle_tapped
clock cut_handle_tapped
settle 3
shot cut_handle_tapped_later
clock cut_handle_tapped_later

# ── LF: a single frame from the second piece ─────────────────────────────────
adb logcat -c
tap 953 48; settle 3      # the export arrow, top right
dump export_dialog
if ! tap_text "Export single frame" >/dev/null 2>&1; then
    swipe 540 1700 540 900 600; settle 2
    tap_text "Export single frame" >/dev/null 2>&1 || echo "no single-frame box"
fi
settle 2
dump export_single
# the frame-time field shows mm:ss.s; put 00:04 in it (inside the second piece)
F=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "00:0" 2>/dev/null | head -1)
echo "frame field: $F"
if [ -n "$F" ]; then
    read -r FX FY <<<"$F"; tap "$FX" "$FY"; settle 1
    key KEYCODE_MOVE_END; for i in 1 2 3 4 5 6 7 8 9 10; do key 67; done
    adb shell input text "00:04"; settle 1
fi
shot export_ready
tap_text "Export Now" >/dev/null 2>&1 || echo "no Export Now"
for i in $(seq 1 30); do
    settle 2
    adb logcat -d | grep -q -E "single-frame: .*(saved|wrote|done)|Export Complete|onExportComplete" && break
done
shot export_done
adb logcat -d | grep -E "single-frame|lead filler" | tail -10
PNG=$(adb shell "find /sdcard -name 'Cut tap*.png' 2>/dev/null" | tr -d '\r' | tail -1)
echo "frame file: $PNG"
if [ -n "$PNG" ]; then
    adb pull "$PNG" "$OUT/frame_from_second_piece.png" >/dev/null
    python3 - "$OUT/frame_from_second_piece.png" <<'PY'
import struct, sys
b = open(sys.argv[1], 'rb').read(32)
w, h = struct.unpack('>II', b[16:24])
print("FRAME SIZE %dx%d (%s)" % (w, h, "tiny: the lead filler sized it" if w < 200 and h < 200 else "project size"))
PY
fi
