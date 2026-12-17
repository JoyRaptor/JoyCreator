# EVD-i (12-17): record a lecture from inside JoyBrush. Joybot's menu > Files has "Record the screen…"; a tap goes
# through Capture's own consent path, so Android's screen-capture screen comes up. That screen is the person's tap:
# this script NEVER taps it (and sets no appops for it). The microphone is granted first so its box does not come up.
# The pill itself (time, Stop) is proven by RecordingPillTest; a real take is the owner's try (EVD-j).
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-60}; }
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO >/dev/null 2>&1
adb logcat -c
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_canvas
if find_ui "Stop recording the screen" | grep -q .; then say "FAIL the recording pill shows while nothing records (00_canvas)"; else say "PASS no recording pill while nothing records"; fi

tap_text "Joybot"; settle 3
tap_text "Files:" || tap_text "Files"; settle 2
shot 10_files
listing 10_files 60
if find_ui "Record the screen" | grep -q .; then say "PASS Files has 'Record the screen…'"; else say "FAIL no 'Record the screen…' row in Files (10_files)"; fi

# Tap the row by the bounds the dump just found (run 49992640787: tap_text printed no tap here and the menu stayed open).
dump 10b_files
xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "=Record the screen…")   # exact: the Files tile's label also says "record the screen"
echo "row centre: '$xy'" | tee -a "$OUT/result.txt"
[ -n "$xy" ] && tap $xy
settle 5
shot 11_after_tap
front=$(adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E "mResumedActivity|topResumedActivity")
echo "front: $front" | tee "$OUT/front.txt"
if echo "$front" | grep -qi "MediaProjectionPermissionActivity\|systemui"; then
    say "PASS the tap brings up Android's screen-capture screen (left alone: the person's tap)"
elif adb logcat -d 2>/dev/null | grep -q "Launching permission dialog"; then
    say "PASS the tap reached the consent path (TransparentPermission: Launching permission dialog); front: $front"
else
    say "FAIL the tap did not reach the consent path (11_after_tap; front: $front)"
fi
listing 11_after_tap 30

if adb logcat -d 2>/dev/null | grep -A2 "FATAL EXCEPTION" | grep -q "$PKG"; then say "FAIL a crash (logcat)"; else say "PASS no crash"; fi
adb logcat -d 2>/dev/null | grep -E "TransparentPermission|ScreenRecording|FATAL" | tail -40 > "$OUT/logcat_record.txt"
cat "$OUT/result.txt"
