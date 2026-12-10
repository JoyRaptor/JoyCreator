# STU-6a: playback frame times per effect card (Steamed Glass first, then the card's other heavy suspects Caustics and
# Stained Glass, against the same clip with no effect). Each TEST project is opened in the editor through the
# debug-only ExportDebugActivity (open_preview), Play is pressed (JoybotWriteProbe press, a real tap as fallback),
# and after about 10 s of playing `dumpsys gfxinfo <pkg> framestats` (reset just before Play) gives p50, p90 and
# janky %, beside the preview's own GL draw-and-swap times (GLPilot lines, every 60 frames). On the emulator the
# numbers are meaningless (software GPU): this run proves the flow. Note 9: tools/phone-queue-scripts/stu6a_fx_timing.ps1.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
SECS="${STU_CLIP_SECS:-30}"
DUR=$((SECS * 1000))
FXS="none steamed_glass caustics stained_glass"

through_intro; settle 2
adb shell am force-stop "$PKG"
make_clip "$SECS" 1280x720
for fx in $FXS; do seed_project "TEST-stu6a-$fx" "TEST stu6a $fx" "$DUR" 0 "$fx" "TEST_stu6a_$fx"; done

# play_point: centre of the Play or pause button from a dump (3 tries), else from the probe's log
play_point() {
    local i xy
    for i in 1 2 3; do
        dump
        xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Play or pause" 0 | head -1)
        [ -n "$xy" ] && { echo "$xy"; return 0; }
        sleep 1
    done
    adb logcat -d -s JoybotProbe:I | grep "press 'Play or pause'" | tail -1 | \
        sed -n 's/.*at \[\([0-9]*\),\([0-9]*\),\([0-9]*\),\([0-9]*\)\].*/\1 \2 \3 \4/p' | \
        awk '{ if ($3 > 0) print int(($1 + $3) / 2), int(($2 + $4) / 2) }'
}

for fx in $FXS; do
    name="play-$fx"
    adb shell am force-stop "$PKG"; settle 2
    probe -e do watch
    adb shell am start -n "$EXPORT_DEBUG" -e project_id "TEST-stu6a-$fx" --ez open_preview true >/dev/null
    settle 14
    tap_text "Got it" >/dev/null 2>&1 && settle 2
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tee "$OUT/${name}_front.txt"
    shot "${name}_opened"
    if ! grep -q FaditorEditorActivity "$OUT/${name}_front.txt"; then add_result "FAIL $name: the editor did not open"; continue; fi
    adb logcat -c
    adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
    probe -e do press -e label "'Play or pause'"
    pressed=$(adb logcat -d -s JoybotProbe:I | grep "press 'Play or pause'" | tail -1)
    echo "probe: $pressed" | tee "$OUT/${name}_press.txt"
    if ! echo "$pressed" | grep -q "pressed=true"; then
        xy=$(play_point)
        echo "fallback tap at $xy" | tee -a "$OUT/${name}_press.txt"
        [ -n "$xy" ] && adb shell input tap $xy
    fi
    sleep 5; shot "${name}_playing"
    sleep 5
    adb shell dumpsys gfxinfo "$PKG" framestats > "$OUT/${name}_gfxinfo.txt"
    adb logcat -d -v epoch > "$OUT/${name}_logcat.txt"
    grep GLPilot "$OUT/${name}_logcat.txt" > "$OUT/${name}_glpilot.txt"
    probe -e do press -e label "'Play or pause'"   # pause again
    python3 - "$OUT/${name}_gfxinfo.txt" "$OUT/${name}_glpilot.txt" "$name" <<'PY' | tee -a "$RESULT"
import re, sys
g = open(sys.argv[1], errors="replace").read()
def num(pat):
    m = re.search(pat, g)
    return m.group(1) if m else "?"
frames = num(r"Total frames rendered:\s*(\d+)")
jank = num(r"Janky frames:\s*\d+\s*\(([\d.]+)%\)")
p50 = num(r"50th percentile:\s*(\d+)ms")
p90 = num(r"90th percentile:\s*(\d+)ms")
# GL thread: each GLPilot line holds the running count and average; the frames between the first and last line
gl = [(float(m.group(1)),) + tuple(map(int, m.groups()[1:])) for m in
      (re.search(r"^\s*([\d.]+)\s.*frame (\d+) last=\d+ms avg=(\d+)ms max=(\d+)ms", l) for l in open(sys.argv[2], errors="replace")) if m]
gl = [g[1:] + (g[0],) for g in gl]
glt = "gl: no GLPilot lines"
if len(gl) >= 2:
    (n0, a0, _, t0), (n1, a1, mx, t1) = gl[0], gl[-1]
    # STU-6a: draws a second against the clip's frame rate (the fix: one draw per decoder frame)
    glt = "gl avg %.1fms over %d frames (running max %dms), %.1f draws/s" % (
        (a1 * n1 - a0 * n0) / max(1, n1 - n0), n1 - n0, mx, (n1 - n0) / max(0.001, t1 - t0))
elif gl:
    glt = "gl avg %dms running (one line)" % gl[0][1]
ok = frames != "?" and int(frames) >= 60
print("%s %s p50 %sms p90 %sms janky %s%% frames %s; %s" % ("PASS" if ok else "FAIL", sys.argv[3], p50, p90, jank, frames, glt)
      + ("" if ok else " (under 60 frames in 10 s: did playback start?)"))
PY
done

adb shell am force-stop "$PKG"
for fx in $FXS; do remove_project "TEST-stu6a-$fx"; done
adb shell rm -f /data/local/tmp/stu_clip.mp4 /data/local/tmp/stu_pic.png
adb shell "run-as $PKG ls files/faditor/projects" > "$OUT/projects_after.txt"
grep -q TEST-stu6a "$OUT/projects_after.txt" && add_result "FAIL cleanup: a TEST-stu6a project is still there" || add_result "PASS cleanup"
key 3
cat "$RESULT"
echo "script done"
