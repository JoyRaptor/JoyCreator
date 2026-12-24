# Found 12-22: after another tab is opened in a TITLE's drawer, every screenshot is the same picture while the screen list and the
# saved project go on changing (runs 51059257674, 51062761783). Is it the app or the emulator? For a plain title and one with an
# effect: frames the app has drawn and the picture after each tab; when it stands still, what every thread is doing, and
# whether leaving and coming back wakes it.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_fB 12 440 || { say "FAIL no test film"; finish; }
frames() { adb shell dumpsys gfxinfo "$PKG" | grep -m1 "Total frames rendered" | grep -oE "[0-9]+"; }
one() {
    local kind=$1 t stuck=0
    make_project "freeze_$kind" "$MEDIA/TEST_fB.mp4" "" || { say "FAIL $kind: no project"; return; }
    pj > "$OUT/${kind}_made.json"
    python3 - "$OUT/${kind}_made.json" "$OUT/${kind}_set.json" "$kind" <<'PY'
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]
o = dict(id="TESTt", text="TEST TEXT", colorInt=-1, centerX=0.5, centerY=0.5, sizeFraction=0.16, rotationDeg=0.0, startMs=0, endMs=12000)
if sys.argv[3] == "fx": o["fx"] = {"cards": [{"id": "invert", "slot": 0}], "nextSlot": 1}
tl["textOverlays"] = [o]
json.dump(p, open(sys.argv[2], "w"))
PY
    put_project "$OUT/${kind}_set.json"
    open_project || { say "FAIL $kind: no timeline"; return; }
    picture_box; seek 30; tap $PX $PY; settle 2
    for k in 1 2; do tap_seen "=Got it" >/dev/null; settle 1; done
    drawer_up || { dtap $PX $PY; settle 4; }
    drawer_up || { say "FAIL $kind: no drawer"; shot "${kind}_none"; return; }
    wake_picture     # without it both kinds stood still at the second tab (run 51073233757)
    shot "${kind}_open"; say "INFO $kind open: frames $(frames)"
    for t in Transform Effects Move Text; do
        open_tab "$t"; settle 3; shot "${kind}_$t"
        say "INFO $kind $t: frames $(frames), same picture as before: $(same_as_last && echo YES || echo no)"
        same_as_last && { stuck=1; break; }
    done
    check "$kind title: every tab of its drawer is drawn" $(( 1 - stuck ))
    if [ $stuck = 1 ]; then
        adb root >/dev/null 2>&1; settle 4; adb wait-for-device
        adb shell "debuggerd -b \$(pidof $PKG)" > "$OUT/${kind}_threads.txt" 2>&1
        adb shell "dumpsys gfxinfo $PKG framestats" > "$OUT/${kind}_gfx.txt"
        adb shell dumpsys SurfaceFlinger > "$OUT/${kind}_sf.txt"
        key KEYCODE_HOME; settle 4; shot "${kind}_home"
        adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" -f 0x20000 >/dev/null; settle 6; shot "${kind}_back"
    fi
    adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST freeze_$kind'" >/dev/null; settle 3
}
one plain
one fx
finish
