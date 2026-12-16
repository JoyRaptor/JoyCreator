# STU-8b: THE SMALL LOOP AND OPACITY DRAWERS FOLLOW THE SELECTED FILM CLIP, on the emulator (sourced by run.sh).
# They read and write the selected clip but showed the clip they were opened on: after a tap on another clip the
# Opacity readout kept the old clip's value while the slider wrote to the new one. A film of two clips, "First part"
# (0-4 s, full opacity) and "Second part" (4-8 s, 40 %). Then:
#   tap First, open Opacity      -> the drawer reads 100%
#   tap Second                   -> it reads 40% (until 12-16 it kept 100%)
#   tap First again              -> 100% again
#   tap Second, keyframes on, move its slider, close, Undo -> Second's 40% comes back (until 12-16 the drawer's undo entry was taken
#                                   on First, the clip it was opened on, so Undo could not)
#   open Loop on Second, tap First -> the editor logs the Loop drawer moving to First (chips are not in a dump)
# Prints RESULT lines and "STU8_SMALL_DRAWERS: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_SMALL_DRAWERS: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
# a screen dump that cannot hand back the PREVIOUS screen
fresh_dump() {
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<hierarchy" /tmp/ui.xml
}
n_of() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" 2>/dev/null | head -1; }
look() {
    shot "$1"
    fresh_dump || { settle 2; fresh_dump; }
    cp /tmp/ui.xml "$OUT/ui_$1.xml" 2>/dev/null
    FULL=$(n_of "=100%"); FORTY=$(n_of "=40%")
    echo "on screen at $1: 100%=$FULL 40%=$FORTY"
}
# the Opacity drawer's own readout (its value text), from the last dump
drawer_value() { python3 - /tmp/ui.xml <<'PY'
import re, sys
s = open(sys.argv[1], encoding="utf-8").read()
for n in re.findall(r"<node [^>]*>", s):
    if "opacity_drawer_value" in n:
        m = re.search(r' text="([^"]*)"', n); print(m.group(1) if m else ""); break
PY
}
seen() { [ "${1:-0}" -ge 1 ] 2>/dev/null && echo 1 || echo 0; }
gone() { [ "${1:-0}" = 0 ] && echo 1 || echo 0; }
both() { [ "$1" = 1 ] && [ "$2" = 1 ] && echo 1 || echo 0; }

PID_DF=emu-small-drawers-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_DF

which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the film)" 0; finish; fi
ffmpeg -loglevel error -y -f lavfi -i color=c=gray:s=720x1280:r=30:d=40 -c:v libx264 -pix_fmt yuv420p /tmp/sd_main.mp4 \
  || { result "make the film" 0; finish; }
adb push /tmp/sd_main.mp4 /data/local/tmp/sd_main.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/sd_main.mp4

python3 - /tmp/sd_project.json <<'PY'
import json, sys
def clip(cid, a, b, name):
    return {"id": cid, "name": name, "sourceUri": "project://main.mp4", "inPointMs": a, "outPointMs": b,
            "sourceDurationMs": 40000, "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0,
            "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none",
            "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
first = clip("sd-main-0000-4000-8000-000000000001", 0, 4000, "First part")
second = clip("sd-main-0000-4000-8000-000000000002", 4000, 8000, "Second part")
second["opacityKeyframes"] = [{"t": 0, "o": 0.4}]
d = {"schemaVersion": 7, "id": "emu-small-drawers-0001", "name": "Small drawers", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [first, second], "overlayClips": [], "rippleMode": "ripple", "audioClips": [],
                  "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/sd_project.json /data/local/tmp/sd_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sd_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sd_main.mp4 $P/main.mp4"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_DF" >/dev/null
settle 12
fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fi

# Places as in stu8_drawer_follow.sh (1080x2220: film strip y 2015, playhead x 540, about 99 px a second).
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
[ -n "$W" ] && [ -n "$H" ] || { W=1080; H=2220; }
sx() { echo $(( $1 * W / 1080 )); }
sy() { echo $(( $1 * H / 2220 )); }
FILM_Y=$(sy 2015)
X_FIRST=$(sx 700)     # about 1.6 s: inside "First part"
X_SECOND=$(sx 1010)   # about 4.7 s from 1.6 s: inside "Second part"
# After the tap on Second the playhead is at about 6.4 s: "First part" (0-4 s) then lies left of x 300.
X_FIRST_LATER=$(sx 200)
# After the tap back on First (about 3 s), "Second part" (4-8 s) lies right of the playhead again.
X_SECOND_LATER=$(sx 900)
echo "screen ${W}x${H}; film y $FILM_Y; x first $X_FIRST, second $X_SECOND, first later $X_FIRST_LATER"

tap "$X_FIRST" "$FILM_Y"; settle 3
fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fi
tap_text "tool_opacity" >/dev/null 2>&1 || { shot sd_no_opacity_tool; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60; result "the Opacity tool is found" 0; finish; }
settle 3
look sd_opacity_first
result "the Opacity drawer opens on 'First part' and reads 100%" "$(seen "$FULL")"

tap "$X_SECOND" "$FILM_Y"; settle 4
look sd_opacity_second
result "tap 'Second part': the Opacity drawer reads its 40%, no longer 100%" "$(both "$(seen "$FORTY")" "$(gone "$FULL")")"

tap "$X_FIRST_LATER" "$FILM_Y"; settle 4
look sd_opacity_first_again
result "tap 'First part' again: the Opacity drawer reads 100% again" "$(both "$(seen "$FULL")" "$(gone "$FORTY")")"

# ── the undo entry belongs to the clip that was changed ─────────────────────────────────────────────────────────
# With 'First part' showing, tap 'Second part', move its slider to about 80 %, close the drawer and press Undo:
# Second part's 40 % comes back. Until 12-16 the drawer's one undo entry was taken on the clip it was opened on
# (First part, unchanged), so nothing was recorded and Undo could not bring the 40 % back.
tap "$X_SECOND_LATER" "$FILM_Y"; settle 4
look sd_undo_second
# Keyframes on first: without them the slider only changes the picture, nothing is saved, and there is no undo.
tap_text "opacity_drawer_keyframe" >/dev/null 2>&1; settle 2
tap "$(sx 778)" "$(sy 270)"; settle 2
look sd_undo_moved
MOVED=$(drawer_value)
echo "Second part after the slider tap: $MOVED"
tap_text "opacity_drawer_close" >/dev/null 2>&1; settle 3
tap_text "btn_undo" >/dev/null 2>&1; settle 3
tap_text "tool_opacity" >/dev/null 2>&1; settle 3
look sd_undo_after
AFTER=$(drawer_value)
echo "Second part: moved to $MOVED, after close and Undo $AFTER"
result "with keyframes on, move Second part's opacity, close, Undo: its 40% comes back (moved to $MOVED, after Undo $AFTER)" \
    "$([ "$AFTER" = "40%" ] && [ -n "$MOVED" ] && [ "$MOVED" != "40%" ] && echo 1 || echo 0)"
tap_text "opacity_drawer_close" >/dev/null 2>&1; settle 2

# ── the Loop drawer moves with the selection (its tile is further along the tool row) ──────────────────────────
swipe "$(sx 950)" "$(sy 2112)" "$(sx 100)" "$(sy 2112)" 400; settle 2
fresh_dump
if tap_text "tool_loop" >/dev/null 2>&1; then
    settle 3
    shot sd_loop_open
    tap "$X_FIRST_LATER" "$FILM_Y"; settle 4
    shot sd_loop_moved
    N_LOOP=$(adb logcat -d | grep -c "Loop drawer follows the selection: RETARGET")
    result "tap 'First part' with the Loop drawer open: the drawer moves to it (log, $N_LOOP)" "$([ "$N_LOOP" -ge 1 ] && echo 1 || echo 0)"
else
    shot sd_no_loop_tool
    echo "INFO the Loop tile was not found on the tool row (not judged)"
fi

echo "the editor's own account of it (log):"
adb logcat -d | grep -E "Opacity drawer follows|Loop drawer follows|Drawer follows the selection" | tail -10
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
