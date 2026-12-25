# FR2-d: while a real recording runs nothing moves; once it has stopped, it does. (capture_*: the emulated camera is on.)
# VERDICT lines: waits, page, goes.
. "$HERE_LIB/lib_owed.sh"
start_clean
say() { echo "$*" | tee -a "$OUT/result.txt"; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
FILES="/sdcard/Android/data/$PKG/files"; D=/sdcard/Documents/JoyCreatorTest; FILM="$FILES/FadCam/Camera/Back/TEST fr2d a.mp4"
takes() {
    local i; for i in $(seq 1 30); do adb logcat -c; sleep 1; adb logcat -d -s RoomDoor | grep -q "takes: " || break; done
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room takes --es do "$1" >/dev/null
    for i in $(seq 1 60); do adb logcat -d -s RoomDoor | grep -q "takes: done" && break; sleep 1; done
    adb logcat -d -s RoomDoor | grep -o "takes: .*" | tr -d '\r'
}
state() {
    echo "INFO $1: $(adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" | grep -o 'name="[a-z_]*recording_in_progress" value="[a-z]*"' | tr '\n' ' ')"
    echo "INFO $1: $(adb shell "dumpsys activity services $PKG" | grep -E "ServiceRecord|isForeground" | tr -d '\r' | tr '\n' ' ')"
}
adb shell mkdir -p $D
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 3
choose_folder || { say "VERDICT FAIL setup: no folder chosen"; exit 0; }
head -c 3000000 /dev/urandom > /tmp/f.bin; adb push /tmp/f.bin /data/local/tmp/f.bin >/dev/null
adb shell "mkdir -p $FILES/FadCam/Camera/Back && cp /data/local/tmp/f.bin '$FILM' && touch -d 2026-12-01T10:00:00 '$FILM'"
adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 8
state before
adb shell am start -n "$PKG/com.fadcam.RecordingStartActivity" >/dev/null; settle 8; shot recording; state recording
on=$(adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" | grep -c '"is_recording_in_progress" value="true"')
got=$(takes move | tail -2); echo "$got"; state after_move
if [ "$on" != 1 ]; then say "VOID waits: no recording was running"
elif echo "$got" | grep -q "copied 0 .*stopped true" && ! adb shell "ls '$D/'" | grep -q "TEST fr2d"; then say "VERDICT PASS waits: nothing moves during a recording"
else say "VERDICT FAIL waits: $got"; fi
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 6
tap_text "Move 1 to your folder" >/dev/null 2>&1; sleep 1; shot page_while_recording
[ "$on" = 1 ] && { adb shell "ls '$D/'" | grep -q "TEST fr2d" && say "VERDICT FAIL page: the button moved it during a recording" || say "VERDICT PASS page: the button moves nothing during a recording (page_while_recording: does it say why?)"; }
adb shell am start -n "$PKG/com.fadcam.RecordingStopActivity" >/dev/null; settle 8; state stopped
got=$(takes move | tail -2); echo "$got"
echo "$got" | grep -q "copied 1 .*stopped false" && adb shell "ls '$D/'" | grep -q "TEST fr2d a.mp4" && say "VERDICT PASS goes: it moves once the recording has stopped" || say "VERDICT FAIL goes: $got"
if adb logcat -d -b crash | grep -q "$PKG"; then say "VERDICT FAIL crash"; adb logcat -d -b crash | head -40; else say "VERDICT PASS no crash"; fi
