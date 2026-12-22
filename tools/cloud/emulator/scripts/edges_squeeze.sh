# Edge hunt 12-22: the phone runs out of room, and files that are in use. Emulator only. Sourced by run.sh.
#   1 phone full: a note keeps what it had and gets the new words once there is room; a project's file is never cut short
#   2 phone full: back up and restore say so in plain words and leave the folder as it was
#   3 a video a project uses cannot be moved to Trash
#   4 the video being watched is renamed, then deleted, by another app: no crash
#   5 a note turned on its side and upright again keeps the words not saved yet
. "$HERE_LIB/lib_app.sh"
# A clean start whatever ran before it on this emulator: the app wiped, the crash list and rotation put back.
adb shell pm clear "$PKG" >/dev/null 2>&1; adb logcat -b all -c 2>/dev/null; adb shell settings put system user_rotation 0
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
crashes() { adb logcat -d -b crash | grep -c "Process: $PKG"; }   # this app only: others fall over on a full phone
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
listing() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-30}"; }
door() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" "$@" >/dev/null; }
note() { adb shell am start -n "$PKG/com.fadcam.ui.library.DocEditActivity" --es doc_path "$1" >/dev/null; settle 6; }
free_kb() { adb shell df -k /data | tail -1 | awk '{print $4}'; }
fill() { # leave next to nothing: one big block first, then small ones until refused
    local k; k=$(free_kb); adb shell "fallocate -l $(( (k - 20000) * 1024 )) /data/local/tmp/full.a" 2>&1
    adb shell "dd if=/dev/zero of=/data/local/tmp/full.b bs=65536 count=4000 2>/dev/null; dd if=/dev/zero of=/data/local/tmp/full.c bs=4096 count=400 2>/dev/null; sync"
    echo "free now: $(free_kb) kB"
}
room() { adb shell rm -f /data/local/tmp/full.a /data/local/tmp/full.b /data/local/tmp/full.c; settle 2; echo "free again: $(free_kb) kB"; }
trap 'room; adb shell settings put system user_rotation 0' EXIT

adb shell mkdir -p "$F/Clips"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=15:duration=8" -c:v libx264 -preset veryfast -pix_fmt yuv420p /tmp/s.mp4
adb push /tmp/s.mp4 "$F/Clips/TEST_used.mp4" >/dev/null; adb push /tmp/s.mp4 "$F/Clips/TEST_watch.mp4" >/dev/null
python3 - <<'PY'
import json
link = "content://com.android.externalstorage.documents/tree/home%3AJoyCreatorTest/document/home%3AJoyCreatorTest%2FClips%2FTEST_used.mp4"
c = {"id": "TU1", "sourceUri": link, "imageClip": False, "inPointMs": 0, "outPointMs": 8000, "sourceDurationMs": 8000, "speedMultiplier": 1.0,
     "audioMuted": False, "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False, "cropPreset": "none",
     "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0, "captionsEnabled": False, "captionStyleId": "pop",
     "captionCenterX": 0.5, "captionCenterY": 0.82, "captionSizeFraction": 0.06, "loopMode": 0, "loopBeforeMs": 0, "loopAfterMs": 0}
json.dump({"schemaVersion": 7, "id": "TEST-used", "name": "TEST used", "createdAt": 1796689329454, "lastModified": 1796689706543,
           "timeline": {"clips": [c], "rippleMode": "ripple", "textOverlays": []}, "canvasPreset": "original",
           "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}, open("/tmp/l.json", "w"))
PY
adb push /tmp/l.json /data/local/tmp/l.json >/dev/null; adb shell chmod 644 /data/local/tmp/l.json
adb shell "run-as $PKG mkdir -p files/faditor/projects/TEST-used && run-as $PKG cp /data/local/tmp/l.json files/faditor/projects/TEST-used/project.json"

echo "######## 5: the words survive a turn of the phone"
adb shell "printf 'first line\n' > $F/TEST_turn.md"
adb shell settings put system accelerometer_rotation 0
note TEST_turn.md; tap_text "=Edit" >/dev/null 2>&1; settle 1; tap 500 700; settle 1
adb shell input text "turned"; adb shell settings put system user_rotation 1; settle 3; shot note_side
adb shell settings put system user_rotation 0; settle 3; shot note_upright; listing note_upright 12
key 4; settle 1; key 4; settle 4
adb shell grep -q turned "$F/TEST_turn.md" && say "PASS 5 words typed just before a turn are kept" || say "FAIL 5 words typed just before a turn are gone"

echo "######## 1: a full phone, a note and a project"
adb shell "printf 'first line\n' > $F/TEST_full.md"
note TEST_full.md; tap_text "=Edit" >/dev/null 2>&1; settle 1; tap 500 700; settle 1
fill; C0=$(crashes)
adb shell input text "squeezed"; settle 5; shot note_full; key 4; settle 1; shot note_full_back; listing note_full_back 14; key 4; settle 4
echo "the note while full: [$(adb shell cat "$F/TEST_full.md" | tr -d '\r')]"
adb shell grep -q "first line" "$F/TEST_full.md" && say "PASS 1 the note kept what it had on a full phone" || say "FAIL 1 the note lost what it had on a full phone"
door -e room studio -e project_id TEST-used; settle 10; shot studio_full; key 3; settle 4
adb shell "run-as $PKG cat files/faditor/projects/TEST-used/project.json" | tr -d '\r' > /tmp/pj.json
python3 -c "import json; d = json.load(open('/tmp/pj.json')); assert d['timeline']['clips']" && say "PASS 1 the project file is whole on a full phone" || say "FAIL 1 the project file is damaged on a full phone"

echo "######## 2: back up on a full phone"
adb shell am force-stop "$PKG"; door -e room backup-to --es name TEST_full.zip; settle 15; shot backup_full; listing backup_full 14
adb shell ls -l "/sdcard/Android/data/$PKG/files/backup-test/" 2>&1
[ "$(crashes)" = "$C0" ] && say "PASS 2 no crash on a full phone" || { say "FAIL 2 the app closed on a full phone"; adb logcat -d -b crash | tail -40 > "$OUT/crash_full.txt"; }
key 4; settle 1; room
adb shell am force-stop "$PKG"; launch_app; settle 8; note TEST_full.md; settle 5; shot note_room; key 4; settle 1; key 4; settle 5
echo "the note with room again: [$(adb shell cat "$F/TEST_full.md" | tr -d '\r')]"
adb shell grep -q squeezed "$F/TEST_full.md" && say "PASS 1 the words typed on a full phone are in the note" || say "FAIL 1 the words typed on a full phone are gone"
door -e room backup-to --es name TEST_ok.zip; wait_for "Backed up" 60 && echo "backup with room: ok" || echo "backup with room: NO"
key 4; settle 1; adb shell rm "$F/TEST_turn.md"; fill
adb shell am force-stop "$PKG"; door -e room restore-from --es name TEST_ok.zip; settle 10; shot restore_full; listing restore_full 14
tap_text "=Restore" >/dev/null 2>&1; settle 12; shot restore_full_done; listing restore_full_done 14
room
adb shell ls "$F" "$F/Clips" | tee "$OUT/after_restore_full.txt"
grep -q TEST_used.mp4 "$OUT/after_restore_full.txt" && adb shell grep -q "first line" "$F/TEST_full.md" && say "PASS 2 a restore on a full phone left what was there" || say "FAIL 2 a restore on a full phone harmed what was there"
adb shell find "$F" | grep -i "joytmp\|\.tmp" && say "FAIL 2 half-written files left behind" || say "PASS 2 nothing half-written left behind"

echo "######## 3: a video a project uses"
adb shell am force-stop "$PKG"; launch_app; settle 9; overlay library 8; tap_text "=All" >/dev/null 2>&1; settle 2
hold_text "TEST_used" 1200; settle 3
tap_text "Move to Trash" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Move to Trash" >/dev/null 2>&1; }
settle 2; shot used_asked; tap_text "Tap again" >/dev/null 2>&1; settle 3; shot used_after; listing used_after 24
adb shell ls "$F/Clips" | grep -q TEST_used && say "PASS 3 a video a project uses stays" || say "FAIL 3 a video a project uses went to Trash"

echo "######## 4: the video being watched changes under the player"
C0=$(crashes)
overlay library 6; tap_text "=All" >/dev/null 2>&1; settle 2; tap_text "TEST_watch" >/dev/null 2>&1; settle 3; shot watching
adb shell mv "$F/Clips/TEST_watch.mp4" "$F/Clips/TEST_watch2.mp4"; settle 7; tap 540 900; settle 1; tap 540 1110; settle 3; shot watch_renamed
adb shell rm "$F/Clips/TEST_watch2.mp4"; settle 1; tap 540 900; settle 1; tap 540 1110; settle 4; shot watch_gone; key 4; settle 3; shot watch_back
[ "$(crashes)" = "$C0" ] && say "PASS 4 the player survives its file going" || { say "FAIL 4 the app closed when the file went"; adb logcat -d -b crash | tail -40 > "$OUT/crash_watch.txt"; }

adb logcat -d -b crash > "$OUT/crash-buffer.txt"
adb logcat -d | grep -i "fadcam\|joy" | tail -1500 > "$OUT/app_log.txt"
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
