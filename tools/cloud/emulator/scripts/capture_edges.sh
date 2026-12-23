# The Capture room when things go wrong: refused camera and microphone, a one-second take, Record tapped twice and mashed,
# another app and a phone call during a take, turning, locking, killing the app mid-take, a full phone, and a double tap
# on the screen recorder. Named capture_* so the emulated camera is on.
# Every take is pulled into $OUT/takes to be measured (length, readable) afterwards. Results: $OUT/result.txt.
# Android's own prompts are answered here only because this is a throwaway emulator; never on a real phone.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
CAM="/sdcard/Android/data/$PKG/files"   # takes are in "Joy Creator/" (old ones in FadCam/)
mkdir -p "$OUT/takes"
in_front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "$1"; }
svc() { adb shell dumpsys activity services "$PKG" 2>/dev/null | grep -c "ServiceRecord.*$1"; }
takes() { adb shell "find $CAM -type f -name '*.mp4' 2>/dev/null" | tr -d '\r' | sort; }
ntakes() { takes | grep -c . ; }
count() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1"; }
see() { dump; [ "$(count "$1")" != 0 ]; }
open_capture() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room capture >/dev/null 2>&1; settle "${1:-6}"; }
# place <label>: the middle of a control, from a screen dump taken while the picture is hidden and still
place() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
alive() { [ -n "$(adb shell pidof "$PKG" | tr -d '\r')" ]; }
crashed() { adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG"; }
newest() { adb shell "find $CAM -type f -name '*.mp4' -exec stat -c '%Y %s %n' {} +" 2>/dev/null | tr -d '\r' | sort -rn | head -1; }
# film <name>: starts a take and waits until footage is really on the disk, so the fault that follows hits a real take.
# This emulator is sometimes too slow to start the recorder's picture engine: then says so and tries again.
film() {   # really filming = pictures are on the disk; 1160 bytes is only the empty head of a file
    local try i b n0
    for try in 1 2 3; do
        n0=$(ntakes); tap $REC
        for i in $(seq 1 25); do
            sleep 1; [ "$(ntakes)" -gt "$n0" ] || continue
            b=$(newest | cut -d' ' -f2); [ "${b:-0}" -gt 5000 ] && { settle 5; echo "film $1: try $try, $(newest | cut -d' ' -f2) bytes on disk before the fault"; return 0; }
        done
        res "INFO $1: try $try, the recorder wrote nothing (services $(svc RecordingService))"
        [ "$(svc RecordingService)" != 0 ] && { tap $REC; settle 6; }
        settle 3
    done
    res "VOID $1: never really filming, so this case proves nothing"; return 1
}
# leaves <name> <files before>: waits for the take to be finished, then reports it
leaves() {
    local i n
    for i in $(seq 1 15); do n=$(ntakes); [ "$n" -gt "$2" ] && [ "$(svc RecordingService)" = 0 ] && break; sleep 1; done
    settle 2; n=$(ntakes)
    if [ "$n" -gt "$2" ]; then
        local f; f=$(adb shell "find $CAM -type f -name '*.mp4' -exec stat -c '%Y %n' {} +" | tr -d '\r' | sort -rn | head -1 | cut -d' ' -f2-)
        adb pull "$f" "$OUT/takes/$1.mp4" >/dev/null 2>&1
        # no ffprobe on the runner: then only the size is reported, and the take is measured on the PC afterwards
        command -v ffprobe >/dev/null && { ffprobe -v error "$OUT/takes/$1.mp4" >/dev/null 2>&1 && res "PASS $1: the take plays" || res "FAIL $1: the take does not open"; }
        res "TAKE $1: $((n - $2)) new, $(stat -c %s "$OUT/takes/$1.mp4" 2>/dev/null) bytes, $(basename "$f")"
    else res "FAIL $1: the take left no file"; fi
}

for p in POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
through_intro; settle 3

# the app's own words, kept from start to end (logcat -c below only empties the phone's buffer)
adb logcat -G 16M >/dev/null 2>&1
(while :; do adb logcat -v time -T 1 2>/dev/null; sleep 0.3; done) | grep --line-buffered -aE "RecordingService|CaptureC|CaptureF|CameraService|GLRecording|FATAL|AndroidRuntime.*(fadcam|Exception)" > "$OUT/recorder_log.txt" &

adb shell am force-stop "$PKG"; settle 2     # another script may have left the Library lying over Capture
open_capture 8; tap_text "Not now" >/dev/null 2>&1; settle 1
see "Hide the picture" && { tap_text "Hide the picture" >/dev/null 2>&1; settle 3; }
shot ready; dump ready; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/controls.txt"
REC=$(place "Start recording"); [ -n "$REC" ] || { res "FAIL setup: no record button"; exit 0; }
echo "record button at $REC"
# a plain take first: when this one fails, nothing below means anything
film plain; n=$(($(ntakes) - 1)); shot plain_take; tap $REC; leaves plain "$n"

# 2. A one-second take
n=$(ntakes); tap $REC; settle 2; tap $REC; leaves one_second "$n"; shot one_second
# 3. Started twice, then mashed by a toddler (eight quick taps); afterwards one more tap must stop anything still running
n=$(ntakes); adb shell "input tap $REC & input tap $REC; wait"; settle 6; shot double_tap
[ "$(svc RecordingService)" != 0 ] && { tap $REC; settle 4; }
[ "$(svc RecordingService)" = 0 ] && res "PASS double tap: one more tap stops it" || res "FAIL double tap: still recording after Stop"
res "INFO double tap: $(($(ntakes) - n)) new file(s)"
n=$(ntakes); for i in 1 2 3 4 5 6 7 8; do adb shell input tap $REC; done; settle 8; shot mashed
dump mashed
if see "Stop recording"; then tap $REC; settle 6; fi
see "Start recording" && res "PASS mashed: the button says Start again" || res "FAIL mashed: the button does not come back to Start"
res "INFO mashed: $(($(ntakes) - n)) new file(s), recorder services: $(svc RecordingService)"
n=$(ntakes); tap $REC; settle 5; tap $REC; leaves after_mash "$n"

# 4. Turn and lock during a take
n=$(ntakes); tap $REC; settle 4
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; settle 4; shot turned
adb shell settings put system user_rotation 0; settle 3; key KEYCODE_POWER; settle 5; key KEYCODE_WAKEUP; settle 2
adb shell wm dismiss-keyguard; settle 3; shot after_lock
[ "$(svc RecordingService)" != 0 ] && res "PASS turn and lock: still recording" || res "FAIL turn and lock: the take stopped by itself"
tap $REC; leaves turn_and_lock "$n"

# 5. A phone call, then the camera app takes the camera
n=$(ntakes); tap $REC; settle 4; adb emu gsm call 5551234 >/dev/null; settle 4; shot call_ringing
adb emu gsm cancel 5551234 >/dev/null; settle 3; open_capture 3
[ "$(svc RecordingService)" != 0 ] && res "PASS call: still recording after it" || res "FAIL call: the take stopped"
tap $REC; leaves phone_call "$n"
adb shell pm grant com.android.camera2 android.permission.ACCESS_FINE_LOCATION >/dev/null 2>&1; adb shell pm grant com.android.camera2 android.permission.ACCESS_COARSE_LOCATION >/dev/null 2>&1
film other_camera; n=$(($(ntakes) - 1)); adb shell am start -a android.media.action.STILL_IMAGE_CAMERA >/dev/null 2>&1; settle 7; shot other_camera
key KEYCODE_HOME; settle 3; open_capture 5; shot back_from_camera; dump back_from_camera
res "INFO other camera: recorder services $(svc RecordingService)"
[ "$(svc RecordingService)" != 0 ] && { tap $REC; settle 3; }
leaves other_camera "$n"

# 6. The app is killed mid-take: the take must still be there and playable, and Capture must open ready to record
film killed; n=$(($(ntakes) - 1))
P=$(adb shell pidof "$PKG" | tr -d '\r'); adb shell "kill -9 $P"; settle 4
open_capture 8; shot after_kill; dump after_kill
leaves killed "$n"
see "Start recording" && res "PASS killed: Capture opens ready to record" || res "LOOK killed: no Start recording in view"
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library >/dev/null 2>&1; settle 8; shot library_after_kill; dump library_after_kill
echo "on the phone: $(takes)"
adb shell am force-stop "$PKG"; settle 2; open_capture 8; see "Start recording" || res "FAIL setup: Capture is not in front for the full-phone steps"

# 7. The phone fills up during a take, then there is no room to start
film full_phone; n=$(($(ntakes) - 1))
FREE=$(adb shell "df -k /data | tail -1" | awk '{print $4}'); FILL=$((FREE - 40 * 1024)); echo "free $FREE k, filling $FILL k"
adb shell "fallocate -l ${FILL}K /data/local/tmp/fill.bin" ; adb shell "df -k /data | tail -1"
settle 8; shot full_phone
for i in $(seq 1 20); do [ "$(svc RecordingService)" = 0 ] && break; sleep 1; done     # a slow machine takes a while to close the file
[ "$(svc RecordingService)" = 0 ] && res "PASS full phone: the take stopped by itself" || res "FAIL full phone: still recording with no room"
leaves full_phone "$n"
adb logcat -c; tap $REC; settle 3; shot no_room_to_start
[ "$(svc RecordingService)" = 0 ] && res "PASS no room: it does not start" || res "FAIL no room: it started"
settle 4; dump no_room; see "Start recording" && res "PASS no room: the button says Start" || res "FAIL no room: the button is stuck"
adb shell rm -f /data/local/tmp/fill.bin; settle 2

# 8. Screen mode: a double tap on Record must ask Android's question once
tap_text "Record the screen" >/dev/null 2>&1; settle 3; shot screen_mode; adb logcat -c
SREC=$(place "Start recording"); adb shell "input tap $SREC & input tap $SREC; wait"; settle 4; shot screen_double_tap
Q=$(adb logcat -d -s ActivityTaskManager:I 2>/dev/null | grep -c "START.*MediaProjectionPermissionActivity")
[ "$Q" = 1 ] && res "PASS screen double tap: asked once" || res "FAIL screen double tap: Android's question opened $Q times"
for i in 1 2 3; do in_front MediaProjectionPermission && { key KEYCODE_BACK; settle 2; }; done
see "Start recording" && res "PASS screen: saying no leaves it ready" || res "FAIL screen: not ready after saying no"
# 9. Sound mode, tapped at once and left mid-take
tap_text "Record sound only" >/dev/null 2>&1; settle 3; shot sound_mode; dump sound_mode
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > "$OUT/sound_controls.txt"
# 10. Refusals last: after a Deny, Android 10 keeps the camera off for this app even when the permission is given back by command,
# which is also the check for a camera that will not open (a work phone does this): Capture must not say "recording"
tap_text "Record with the camera" >/dev/null 2>&1 || tap_text "=Camera" >/dev/null 2>&1; settle 2; shot back_to_camera
# the installer grants everything (-g): take the camera and microphone back, or the refusals test nothing
for p in CAMERA RECORD_AUDIO; do adb shell pm revoke "$PKG" "android.permission.$p"; done
adb shell dumpsys package "$PKG" | grep -E "permission.(CAMERA|RECORD_AUDIO): granted"
adb shell am force-stop "$PKG"; settle 2
# 1. Refused permissions, twice, then Record anyway
open_capture; shot refused_first; dump refused_first
tap_text "Not now" >/dev/null 2>&1; settle 2
see "Allow the camera" && res "PASS refused: Capture says it needs the camera" || res "LOOK refused: no camera ask in the picture's place"
for i in 1 2; do
    tap_text "Start recording" >/dev/null 2>&1; settle 3; shot "refused_ask_$i"; dump "refused_ask_$i"
    tap_text "=Allow" >/dev/null 2>&1; settle 3; shot "refused_android_$i"
    tap_text "=Deny" >/dev/null 2>&1 || tap_text "Deny" >/dev/null 2>&1; settle 2
    tap_text "Deny" >/dev/null 2>&1; settle 2; tap_text "Deny" >/dev/null 2>&1; settle 2
    shot "refused_after_$i"; dump "refused_after_$i"
    key KEYCODE_BACK; settle 1; open_capture 3
done
[ "$(svc RecordingService)" = 0 ] && res "PASS refused: nothing records without permission" || res "FAIL refused: the recorder runs without permission"
adb shell pm grant "$PKG" android.permission.CAMERA; adb shell appops set "$PKG" CAMERA allow; settle 1   # Deny leaves the inner switch off
open_capture; tap_text "Not now" >/dev/null 2>&1; settle 1
tap_text "Hide the picture" >/dev/null 2>&1; settle 2
tap_text "Start recording" >/dev/null 2>&1; settle 3; shot mic_refused_record; dump mic_refused
see "microphone" && res "PASS mic refused: Record says it needs the microphone" || res "FAIL mic refused: Record says nothing about the microphone"
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO; adb shell am force-stop "$PKG"; settle 2; open_capture 8
tap $REC; settle 14; shot camera_off; dump camera_off
see "Start recording" && res "PASS camera off: the button says Start again" || res "FAIL camera off: it says it is recording"
settle 6; shot camera_off_later
crashed && res "FAIL a crash (logcat)" || res "PASS no crash"
adb logcat -d -b crash > "$OUT/crash_buffer.txt" 2>/dev/null
adb pull "$CAM" "$OUT/all_takes" >/dev/null 2>&1
echo "script done"
