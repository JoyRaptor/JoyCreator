# FR2-b owed proof (12-11): with no Joy Creator folder chosen (a fresh install: the emulator never picks one), a camera take
# lands inside the app's own folder with a readable name ("Camera 2026-12-11 18.43.mp4"), never a FadCam_ name. A photo too
# when its button takes one (INFO only: the emulated camera may not give a still).
# Named capture_* so emulator.yml turns the emulated camera on.
# VERDICT PASS: a new camera file named "Camera <date>"; FAIL: a new FadCam_/Faditor_/DualCam_ name, or no new file.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
FILES="/sdcard/Android/data/$PKG/files"
names() { adb shell "find $FILES -type f \( -name '*.mp4' -o -name '*.jpg' -o -name '*.jpeg' -o -name '*.webm' \) 2>/dev/null" | tr -d '\r' | sort; }
open_capture() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 8; }
dismiss() { for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done; }
# The live picture keeps the screen reader out, so buttons are read while the picture is hidden and tapped by place.
at() { local b; b=$(python3 "$HERE_LIB/uia.py" list "$OUT/ui_$1.xml" 2>/dev/null | grep -m1 -F "$2" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),'); [ -n "$b" ] || return 1; set -- $b; tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); }
first_of() { local d n="$1"; shift; for d in "$@"; do python3 "$HERE_LIB/uia.py" list "$OUT/ui_$n.xml" 2>/dev/null | grep -qF "$d" && { echo "$d"; return 0; }; done; return 1; }

through_intro
settle 2
open_capture; dismiss
tap_text "Hide the picture" >/dev/null 2>&1; settle 3
dump >/dev/null 2>&1; cp /tmp/ui.xml "$OUT/ui_cap.xml"
shot cap_screen
names > /tmp/before.txt
echo "INFO files before: $(wc -l < /tmp/before.txt)"
rec=$(first_of cap "Start recording" "Record" "record")
if [ -z "$rec" ]; then say "VERDICT FAIL setup: no record button on the Capture screen (cap_screen.png)"; exit 0; fi
echo "INFO record button: '$rec'"
tap_text "Show the picture" >/dev/null 2>&1; settle 2
at cap "$rec"; settle 8
shot cap_recording
at cap "$rec"; settle 8
shot cap_stopped
ph=$(first_of cap "Take a photo" "Photo")
if [ -n "$ph" ]; then at cap "$ph"; settle 6; fi
names > /tmp/after.txt
comm -13 /tmp/before.txt /tmp/after.txt > "$OUT/new_files.txt"
echo "INFO new files:"; sed 's/^/  /' "$OUT/new_files.txt"
cam=$(grep -c '/Camera 20[0-9][0-9]-[0-9][0-9]-[0-9][0-9] ' "$OUT/new_files.txt")
old=$(grep -cE '/(FadCam_|FadRec_|FadShot_|DualCam_|Faditor_)[^/]*$' "$OUT/new_files.txt")
photo=$(grep -c '/Photo 20[0-9][0-9]-' "$OUT/new_files.txt")
if [ "$old" -gt 0 ]; then say "VERDICT FAIL a new recording still has a FadCam-era name ($(grep -E '/(FadCam_|FadRec_|FadShot_|DualCam_|Faditor_)' "$OUT/new_files.txt" | head -1 | sed 's|.*/||'))"
elif [ "$cam" -gt 0 ]; then say "VERDICT PASS the camera take with no folder chosen is named $(grep -m1 '/Camera 20' "$OUT/new_files.txt" | sed 's|.*/||') inside the app's own folder"
elif [ -s "$OUT/new_files.txt" ]; then say "VERDICT FAIL the take's name is neither readable nor FadCam's: $(head -1 "$OUT/new_files.txt" | sed 's|.*/||')"
else say "VERDICT FAIL setup: the take left no new file (cap_recording.png)"; fi
if [ -n "$ph" ]; then
    if [ "$photo" -gt 0 ]; then say "INFO the photo is named $(grep -m1 '/Photo 20' "$OUT/new_files.txt" | sed 's|.*/||')"
    else say "INFO no readable-named photo appeared (the emulated camera may give no still)"; fi
fi
