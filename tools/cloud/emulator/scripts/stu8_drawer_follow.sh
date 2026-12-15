# STU-8b: THE OPEN DRAWER FOLLOWS WHAT IS SELECTED, on the emulator (sourced by run.sh).
# Owner 12-12: "the drawer was still the last thing's". A project with a film of two clips ("First part" 0-4 s,
# "Second part" 4-40 s) and a 40 s picture-in-picture named "Bars". The PiP is tapped on its lane and its drawer is
# opened with the Adjust tool. Then:
#   tap the first film clip   -> the drawer shows "First part" (until 12-15 it stayed on the PiP)
#   tap the second film clip  -> the drawer shows "Second part" (it stayed on the first)
#   tap the PiP's tape         -> the drawer is the PiP's again (it always followed from object to object)
#   tap empty lane space       -> the PiP is let go and the drawer closes (it stayed)
# A tap on the film clip that is already selected is NOT a way to "nothing selected": the same tap moves the
# playhead into that clip and the editor selects the clip under the playhead again (run 49563624054), so the
# drawer rightly stays on it. That step was in this check once and is gone.
# The verdict is read from the screen (the drawer's title and its tab names); every step leaves a picture.
# Prints RESULT lines and "STU8_DRAWER_FOLLOW: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "STU8_DRAWER_FOLLOW: $PASSN passed, $FAILN failed"; [ "$FAILN" = 0 ]; exit $?; }
# a screen dump that cannot hand back the PREVIOUS screen
fresh_dump() {
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<hierarchy" /tmp/ui.xml
}
n_of() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" 2>/dev/null | head -1; }
# look <label>: a picture and a fresh dump; sets how many of each are on screen:
#   OPEN       the drawer's "Name this item" pencil (any object's drawer is up)
#   BARS FIRST SECOND   the drawer's title starts with the object's own name ("Bars · Video overlay")
#   TRANSFORM  the Transform tab, which only an object on a lane has (a film clip's drawer has none)
look() {
    shot "$1"
    fresh_dump || { settle 2; fresh_dump; }
    cp /tmp/ui.xml "$OUT/ui_$1.xml" 2>/dev/null
    OPEN=$(n_of "=Name this item")
    BARS=$(n_of "Bars"); FIRST=$(n_of "First part"); SECOND=$(n_of "Second part")
    TRANSFORM=$(n_of "=Transform")
    echo "on screen at $1: drawer=$OPEN Bars=$BARS First=$FIRST Second=$SECOND Transform-tab=$TRANSFORM"
    [ "$OPEN" = 0 ] || python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "name this\|Tap to name" | head -3
}
seen() { [ "${1:-0}" -ge 1 ] 2>/dev/null && echo 1 || echo 0; }
gone() { [ "${1:-0}" = 0 ] && echo 1 || echo 0; }
both() { [ "$1" = 1 ] && [ "$2" = 1 ] && echo 1 || echo 0; }

PID_DF=emu-drawer-follow-0001
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
P=files/faditor/projects/$PID_DF

# ── media: a black 720x1280 film and a bright 640x360 test pattern for the PiP (as stu8_pip_cut.sh) ─────────────
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
which ffmpeg >/dev/null || { sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1; }
if ! command -v ffmpeg >/dev/null 2>&1; then result "ffmpeg on the runner (needed for the two videos)" 0; finish; fi
ffmpeg -loglevel error -y -f lavfi -i color=c=black:s=720x1280:r=30:d=40 -c:v libx264 -pix_fmt yuv420p /tmp/df_main.mp4 \
  && ffmpeg -loglevel error -y -f lavfi -i smptebars=size=640x360:rate=30:duration=40 -c:v libx264 -pix_fmt yuv420p /tmp/df_pip.mp4 \
  || { result "make the two videos" 0; finish; }
adb push /tmp/df_main.mp4 /data/local/tmp/df_main.mp4 >/dev/null
adb push /tmp/df_pip.mp4 /data/local/tmp/df_pip.mp4 >/dev/null
adb shell chmod 644 /data/local/tmp/df_main.mp4 /data/local/tmp/df_pip.mp4

python3 - /tmp/df_project.json <<'PY'
import json, sys
def clip(cid, uri, a, b, name):
    return {"id": cid, "name": name, "sourceUri": uri, "inPointMs": a, "outPointMs": b, "sourceDurationMs": 40000,
            "speedMultiplier": 1.0, "audioMuted": True, "volumeLevel": 1.0, "rotationDegrees": 0,
            "flipHorizontal": False, "flipVertical": False, "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0,
            "cropRight": 1.0, "cropBottom": 1.0}
first = clip("df-main-0000-4000-8000-000000000001", "project://main.mp4", 0, 4000, "First part")
second = clip("df-main-0000-4000-8000-000000000002", "project://main.mp4", 4000, 40000, "Second part")
pip = clip("df-pip-0000-4000-8000-000000000003", "project://pip.mp4", 0, 3000, "Bars")   # 3 s: the lane is empty after it
key = lambda v: [{"t": 0, "v": v, "e": "LINEAR"}]
pip.update({"layerId": "video", "overlayStartMs": 0,
            "overlayTransform": {"x": key(0.5), "y": key(0.45), "scale": key(0.7), "rotation": key(0.0)}})
d = {"schemaVersion": 7, "id": "emu-drawer-follow-0001", "name": "Drawer follows", "createdAt": 1795889329454,
     "lastModified": 1795889706543,
     "timeline": {"clips": [first, second], "overlayClips": [pip], "rippleMode": "ripple", "audioClips": [],
                  "textOverlays": []},
     "canvasPreset": "original",
     "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/df_project.json /data/local/tmp/df_project.json >/dev/null

through_intro
adb shell am force-stop "$PKG"; settle 2
adb shell "run-as $PKG rm -rf $P; run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/df_project.json $P/project.json && run-as $PKG cp /data/local/tmp/df_main.mp4 $P/main.mp4 && run-as $PKG cp /data/local/tmp/df_pip.mp4 $P/pip.mp4"
adb logcat -c
adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_DF" >/dev/null
settle 12
fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fi

# ── where things are: the film opens with the playhead on its first moment, in the middle of the timeline ──────
# Measured on the 1080x2220 emulator phone (run 49556570771, 03_cut_selected.png): the PiP's lane is at y 1893, the
# film strip at y 2015, the playhead at x 540 and one second of film is about 99 px wide. Scaled to this screen.
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
[ -n "$W" ] && [ -n "$H" ] || { W=1080; H=2220; }
sx() { echo $(( $1 * W / 1080 )); }
sy() { echo $(( $1 * H / 2220 )); }
LANE_Y=$(sy 1893); FILM_Y=$(sy 2015)
X_FIRST=$(sx 700)     # about 1.6 s: inside "First part" (0-4 s), and inside the PiP's tape
X_SECOND=$(sx 1010)   # about 4.7 s: inside "Second part"
# Every tap on the film moves the playhead to the tapped moment, so the timeline slides left under the finger:
# after the two film taps the playhead is at about 6.4 s and the PiP (0 to 3 s) lies from the left edge to x 206.
X_PIP_LATER=$(sx 150)   # then: about 2.4 s, inside the PiP's tape
X_EMPTY=$(sx 800)       # then: about 9 s, on the PiP's lane but past its end: empty lane space
echo "screen ${W}x${H}; lane y $LANE_Y, film y $FILM_Y; x first $X_FIRST, second $X_SECOND, PiP later $X_PIP_LATER, empty $X_EMPTY"

# open_pip_drawer: tap the PiP's tape, then the Adjust tool (which opens the selected PiP's own drawer)
open_pip_drawer() {
    tap "$X_FIRST" "$LANE_Y"; settle 3
    fresh_dump; if [ "$(n_of "Got it")" != 0 ]; then tap_text "Got it" >/dev/null; settle 2; fi
    tap_text "tool_adjustment" >/dev/null 2>&1 || return 1
    settle 3
}

open_pip_drawer || { shot df_no_adjust_tool; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60; result "the Adjust tool is found" 0; finish; }
look df_pip_drawer
PIP_OPEN=$(both "$(seen "$BARS")" "$(seen "$TRANSFORM")")
result "the picture-in-picture's drawer opens (its name 'Bars' and its Transform tab are on screen)" "$PIP_OPEN"
if [ "$PIP_OPEN" != 1 ]; then python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | tail -40; finish; fi

# ── tap the first film clip: the drawer is that clip's now ───────────────────────────────────────────────────────
tap "$X_FIRST" "$FILM_Y"; settle 4
look df_first_clip
result "tap a film clip: the drawer shows that clip ('First part'), no longer the picture-in-picture" \
    "$(both "$(seen "$FIRST")" "$(both "$(gone "$BARS")" "$(gone "$TRANSFORM")")")"

# ── tap the second film clip: the drawer moves on ────────────────────────────────────────────────────────────────
tap "$X_SECOND" "$FILM_Y"; settle 4
look df_second_clip
result "tap the next film clip: the drawer shows 'Second part', no longer 'First part'" \
    "$(both "$(seen "$SECOND")" "$(gone "$FIRST")")"

# ── tap the PiP's tape: the drawer goes from object to object, as it always did ──────────────────────────────────
tap "$X_PIP_LATER" "$LANE_Y"; settle 4
look df_pip_again
AGAIN=$(both "$(seen "$BARS")" "$(seen "$TRANSFORM")")
result "tap the picture-in-picture's tape: the drawer is the picture-in-picture's again" "$AGAIN"

# ── tap empty lane space: nothing is selected, and the drawer has nothing to show ────────────────────────────────
if [ "$AGAIN" = 1 ]; then
    tap "$X_EMPTY" "$LANE_Y"; settle 4
    look df_empty_space
    result "tap empty lane space: the picture-in-picture is let go and its drawer closes" \
        "$(both "$(gone "$OPEN")" "$(both "$(gone "$BARS")" "$(gone "$TRANSFORM")")")"
fi

echo "the editor's own account of it (log):"
adb logcat -d | grep -E "Drawer follows the selection|Drawer after a project swap" | tail -8
N_FATAL=$(adb logcat -d | grep -c "FATAL EXCEPTION")
result "no crash on the way" "$([ "$N_FATAL" = 0 ] && echo 1 || echo 0)"
finish
