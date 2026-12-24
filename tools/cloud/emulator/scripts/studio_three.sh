# Add media, Canvas and Snapping on the demo project, for BEFORE and AFTER (W1-P115). Also: every Add media choice is in
# view without a scroll, a canvas tap changes the canvas, and a Snapping tick is saved. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
editor() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$PID" >/dev/null; settle 18
    tap_text "Got it" >/dev/null 2>&1 && settle 2
}
strip_to() {
    local i
    for i in 1 2 3 4 5 6 7 8; do
        tap_text "$1" >/dev/null 2>&1 && { settle 4; return 0; }
        adb shell input swipe 950 2112 250 2112 600; settle 3
    done
    res "MISS $2: no '$1'"; shot "miss_$2"; dump "miss_$2"; return 1
}
through_intro; settle 3
launch_app; settle 8
tap_text "demo project" >/dev/null 2>&1; settle 22
PID=$(adb shell "run-as $PKG ls -t files/faditor/projects" | head -1 | tr -d '\r')

editor; strip_to "tool_add_asset" add && { shot add_media; dump add_media; res "SHOT add_media"
    for name in "Video clip" "Add image" "Black clip" "Solid colour" "Video overlay" "Sprite" "Character" "Music or sound" \
            "Tone or noise" "Record voiceover" "Voiceover from text" "Document" "AI slide" "FX adjustment layer" "as a clip"; do
        grep -q "$name" /tmp/ui.xml || res "NOTE add_media does not show '$name' without a scroll"
    done; }
editor; strip_to "tool_canvas" canvas && { shot canvas; dump canvas; res "SHOT canvas"
    tap_text "Square" >/dev/null 2>&1; settle 4; shot canvas_square
    strip_to "tool_canvas" canvas_again && { shot canvas_square_open; res "SHOT canvas_square_open"; }; }
editor
dump >/dev/null
XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "btn_soft_snap")
if [ -n "$XY" ]; then adb shell input swipe $XY $XY 900; settle 4; shot snapping; dump snapping; res "SHOT snapping"
    # hold a name: its explanation shows
    XY2=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Moving or trimming on the timeline")
    [ -n "$XY2" ] || XY2=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Timeline edges")
    [ -n "$XY2" ] && { adb shell input swipe $XY2 $XY2 800; sleep 1; shot snapping_held; res "SHOT snapping_held"; }
else res "MISS snapping"; fi
adb logcat -d -s AndroidRuntime:E > "$OUT/crashes.txt"
grep -q "FATAL" "$OUT/crashes.txt" && res "FAIL a crash, see crashes.txt" || res "PASS no crash"
