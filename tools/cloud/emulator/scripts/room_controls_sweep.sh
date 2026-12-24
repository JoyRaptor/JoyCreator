# Every room, looked over for nameless, covered, clipped and tiny buttons, and anywhere Joybot lies over a button:
# upright, sideways, and upright with Android's large text. The list is $OUT/faults.txt; each line has its picture.
# room_faults.py does the reading; the app's own view dump is used, so moving screens can be read too.
. "$HERE_LIB/lib_joybot.sh"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
through_intro; settle 3
look() {   # look <name> <width> <height>
    vdump; cp /tmp/ui.xml "$OUT/ui_$1.xml"; shot "$1"
    python3 "$HERE_LIB/room_faults.py" /tmp/ui.xml "$2" "$3" 315 "$1" | tee -a "$OUT/faults.txt"
}
go() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room "$1" >/dev/null 2>&1; settle "${2:-9}"; tap_text "Got it" >/dev/null 2>&1; }
ROOMS="lobby library studio-new joybrush-new avatar storyboard packs trash settings projects supplies joybot-chat whatsnew detect"
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
for r in $ROOMS; do go "$r" 11; look "$r" 1080 2220; done
adb shell settings put system user_rotation 1; settle 3
for r in lobby library studio-new joybrush-new avatar settings joybot-chat; do go "$r" 11; look "${r}_sideways" 2220 1080; done
adb shell settings put system user_rotation 0
adb shell settings put system font_scale 1.3; settle 3
for r in lobby library studio-new joybrush-new avatar settings supplies joybot-chat; do go "$r" 11; look "${r}_bigtext" 1080 2220; done
adb shell settings put system font_scale 1.0
# the rooms drawn by the graphics chip last: they can starve this emulator
for r in textlab vislab; do go "$r" 20; look "$r" 1080 2220; done
adb logcat -d -b crash 2>/dev/null | grep -aq "$PKG" && res "FAIL a crash (logcat)" || res "PASS no crash"
adb logcat -d -b crash > "$OUT/crash_buffer.txt" 2>/dev/null
echo "script done"
