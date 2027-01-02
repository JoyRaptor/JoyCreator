# STU-w-paintframe: painted on a Studio frame in JoyBrush and not sent yet; the person goes Home, Android really ends the app's
# process (am kill, as when memory runs out; a test inside the app cannot do that, it would end itself), and the app is opened
# again from its icon. The paint must still be there, and Back must still take it to Studio. VERDICT lines: PASS / FAIL / NOTHING PROVEN.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
alive() { adb shell pidof "$PKG" | tr -d '\r'; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
pictures() { adb shell "run-as $PKG sh -c 'cat files/faditor/projects/*/project.json'" 2>/dev/null | grep -o '"imageUri"' | wc -l; }
seed_picture_project || echo "seed_picture_project stopped early"
settle 3
list() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
echo "== 1. the Add image sheet"
# the seeded picture is selected, so its tools fill the strip: Add (tool_add_asset) is further along; slide the strip to it
for i in 1 2 3 4 5 6; do
    dump add_find
    python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "tool_add_asset" | head -2
    xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "tool_add_asset")
    if [ -n "$xy" ] && [ "${xy%% *}" -gt 20 ] && [ "${xy%% *}" -lt 1060 ]; then tap $xy; echo "tap Add at $xy"; break; fi
    swipe 950 2112 150 2112 400; settle 2
    # still none after three slides: tap the picture's own timeline bar to let go of it, then look for Add again
    [ "$i" = 3 ] && { tap 780 1893; settle 2; tap_text "=Add" >/dev/null 2>&1 && { echo "tap Add after letting go"; break; }; }
done
settle 3
tap_text "Add image" >/dev/null 2>&1; settle 3
shot add_image_sheet; list add_image_sheet 25
tap_text "Paint on this frame" >/dev/null 2>&1 || { echo "no Paint on this frame row (expected on a build without DOOR-4)"; echo "script done"; exit 0; }
echo "== 2. JoyBrush opens on the frame"
settle 5; shot getting_frame
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "JoyBrushActivity" && break
    settle 5
done
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"
settle 3; shot joybrush_frame_note
settle 8; shot joybrush_frame; list joybrush_frame 40
echo "== 3. a mark on the top layer"
adb shell input swipe 300 900 800 1300 600; settle 2
adb shell input swipe 300 1300 800 900 600; settle 3
shot joybrush_painted
echo "== 4. Home, and the process is ended"
BEFORE=$(pictures); PID=$(alive)
[ "$BEFORE" -ge 1 ] || { say "NOTHING PROVEN: the project's own picture cannot be read"; exit 1; }
key KEYCODE_HOME; settle 8
adb shell am kill "$PKG"; settle 4
NOW=$(alive)
case " $NOW " in *" $PID "*) say "NOTHING PROVEN: am kill left process $PID alone"; exit 1 ;; *) say "ended process $PID" ;; esac
echo "== 5. opened again from its icon"
COMP=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" | tr -d '\r' | tail -1)
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n "$COMP"
for i in $(seq 1 20); do front | grep -q JoyBrushActivity && break; settle 2; done
settle 8; shot opened_again; list opened_again 30
if front | grep -q JoyBrushActivity; then say "PASS the drawing is in front again"; else say "FAIL in front after the kill: $(front)"; exit 1; fi
echo "== 6. Back"
key KEYCODE_BACK
for i in $(seq 1 30); do front | grep -q FaditorEditorActivity && break; settle 2; done
settle 12; shot back_in_studio; list back_in_studio 50
if front | grep -q FaditorEditorActivity; then say "PASS Back leads to Studio"; else say "FAIL Back leads to: $(front)"; exit 1; fi
AFTER=$(pictures)
if [ "$AFTER" -gt "$BEFORE" ]; then say "PASS the paint is a new picture in the project ($BEFORE, then $AFTER)"; else say "FAIL pictures in the project: $BEFORE, then $AFTER"; exit 1; fi
echo "script done"
