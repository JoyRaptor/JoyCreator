# STU-1tc: on a phone whose Files app is switched off, the Add sheet's ways to a file say so and the editor stays open.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-nopick '{}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
appid() { adb shell pidof com.fadcam.beta | tr -d '\r' | awk '{print $1}'; }
open_studio TEST-nopick; see nopick_open
for p in com.android.documentsui com.google.android.documentsui; do adb shell pm disable-user --user 0 $p >/dev/null 2>&1; done; settle 3
adb shell pm list packages -d | grep documentsui || echo "no picker listed as off"
PID=$(appid)
way() {   # <name for the pictures> <row on the Add sheet> [row on the sheet after it]
    tap_text "Add a video, picture or sound" >/dev/null 2>&1; settle 3; see "nopick_sheet_$1"
    has "$2" && r=1 || r=0; yes_no "$2 is on the Add sheet" $r
    tap_text "$2" >/dev/null 2>&1
    if [ -n "$3" ]; then
        settle 2; has "$3" && r=1 || r=0; yes_no "$2 offers $3" $r
        tap_text "$3" >/dev/null 2>&1
    fi
    settle 1; see "nopick_after_$1"; settle 3
    NOW=$(appid)
    [ -n "$NOW" ] && [ "$NOW" = "$PID" ] && r=1 || r=0; yes_no "$2: the editor is still running" $r
    has "${4:-Add a video, picture or sound}" && r=1 || r=0; yes_no "$2: Studio is still in front" $r
    [ -n "$4" ] && { tap_text "Cancel" >/dev/null 2>&1; settle 2; }
    [ "$r" = 1 ] && [ "$NOW" = "$PID" ] || { open_studio TEST-nopick; PID=$(appid); }
}
way picture "Add image" "Files"
way clip "Image as clip" "Browse files" "Browse files"   # our own tray stays up behind it
way sound "Music or sound"
n=$(adb logcat -d | grep -c "nothing on this phone opens"); [ "$n" -ge 3 ] && r=1 || r=0; yes_no "all three really asked for a picker that is not there ($n)" $r
adb shell pm enable com.android.documentsui >/dev/null 2>&1; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
