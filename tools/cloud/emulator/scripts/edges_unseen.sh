# Four things built in the edge hunt of 12-22 that nobody had seen. Emulator only. Sourced by run.sh.
#   1 the intro on a very small screen: Joybot is off the app's name (a picture to look at)
#   2 a video that cannot play: the message is below the file name (a picture and the two places)
#   3 a note that can be kept nowhere: Back asks, Stay stays, and with room again the words are saved
#   4 back up and restore on a full phone say "There is no room left"
. "$HERE_LIB/lib_app.sh"
adb shell pm clear "$PKG" >/dev/null 2>&1; adb logcat -b all -c 2>/dev/null; adb shell settings put system user_rotation 0
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
seen() { find_ui "$1" | grep -q .; }   # find_ui by itself always says yes
F=/sdcard/Documents/JoyCreatorTest
SIZE0=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); DENS0=$(adb shell wm density | tail -1 | grep -oE '[0-9]+')
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
listing() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-30}"; }
door() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" "$@" >/dev/null; }
note() { adb shell am start -n "$PKG/com.fadcam.ui.library.DocEditActivity" --es doc_path "$1" >/dev/null; settle 6; }
free_kb() { adb shell df -k /data | tail -1 | awk '{print $4}'; }
fill() {
    local k; k=$(free_kb); adb shell "fallocate -l $(( (k - 20000) * 1024 )) /data/local/tmp/full.a" 2>&1
    adb shell "dd if=/dev/zero of=/data/local/tmp/full.b bs=65536 count=4000 2>/dev/null; dd if=/dev/zero of=/data/local/tmp/full.c bs=4096 count=400 2>/dev/null; sync"
    echo "free now: $(free_kb) kB"
}
room() { adb shell rm -f /data/local/tmp/full.a /data/local/tmp/full.b /data/local/tmp/full.c; settle 2; echo "free again: $(free_kb) kB"; }
normal() { adb shell wm size "$SIZE0"; adb shell wm density "$DENS0"; adb shell settings put system font_scale 1.0; settle 4; }
trap 'room; normal' EXIT

echo "######## 1: the intro on very small screens"
for s in "640x1136 320 1.3 small" "480x800 240 1.0 smaller" "480x800 320 1.3 smallest"; do
    set -- $s; adb shell am force-stop "$PKG"; adb shell wm size "$1"; adb shell wm density "$2"; adb shell settings put system font_scale "$3"; settle 5
    launch_app; settle 10; shot "intro_$4"; listing "intro_$4" 14
done
normal; adb shell am force-stop "$PKG"; settle 2

adb shell mkdir -p "$F/Clips"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"

echo "######## 2: a video that cannot play"
head -c 300000 /dev/urandom > /tmp/broken.mp4
adb push /tmp/broken.mp4 "$F/Clips/TEST_broken_with_a_rather_long_name.mp4" >/dev/null
adb shell am force-stop "$PKG"; launch_app; settle 9; overlay library 8; tap_text "=All" >/dev/null 2>&1; settle 2; shot library
tap_text "TEST_broken" >/dev/null 2>&1; settle 8; shot broken; listing broken 24
key 4; settle 2

echo "######## 3: a note that can be kept nowhere"
adb shell "printf 'first line\n' > $F/TEST_ask.md"
note TEST_ask.md; tap_text "=Edit" >/dev/null 2>&1; settle 1; tap 500 700; settle 1
# No room set aside either: a plain file stands where the app's own copies would go.
adb shell "run-as $PKG rm -r files/doc_drafts; run-as $PKG touch files/doc_drafts"
fill
adb shell input text "asked"; settle 5; key 4; settle 1
seen "aren't saved" || { key 4; settle 6; }
shot note_asks; listing note_asks 16
seen "new words aren't saved" && say "PASS 3 Back asks when the words can be kept nowhere" || say "FAIL 3 Back did not ask"
tap_text "=Stay" >/dev/null 2>&1; settle 2; shot note_stays; listing note_stays 12
seen "asked" && say "PASS 3 staying keeps the words on the screen" || say "FAIL 3 the words are not on the screen after staying"
room
key 4; settle 1; key 4; settle 6; shot note_left
adb shell grep -q asked "$F/TEST_ask.md" && adb shell grep -q "first line" "$F/TEST_ask.md" && say "PASS 3 with room again they are saved on the way out" || say "FAIL 3 the words did not reach the note"
adb shell "run-as $PKG rm -f files/doc_drafts"

echo "######## 4: back up and restore on a full phone"
adb shell am force-stop "$PKG"; door -e room backup-to --es name TEST_ok.zip; wait_for "Backed up" 60 && echo "backup with room: ok" || echo "backup with room: NO"
key 4; settle 1; adb shell rm "$F/TEST_ask.md"; fill
adb shell am force-stop "$PKG"; door -e room backup-to --es name TEST_full.zip; settle 15; shot backup_full; listing backup_full 14
seen "There is no room left" && say "PASS 4 a back up says there is no room" || say "FAIL 4 a back up does not say there is no room"
adb shell am force-stop "$PKG"; door -e room restore-from --es name TEST_ok.zip; settle 10; tap_text "=Restore" >/dev/null 2>&1; settle 12; shot restore_full; listing restore_full 14
seen "There is no room left" && say "PASS 4 a restore says there is no room" || say "FAIL 4 a restore does not say there is no room"
room
[ "$(adb logcat -d -b crash | grep -c "Process: $PKG")" = 0 ] && say "PASS no crash" || say "FAIL the app closed"
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
