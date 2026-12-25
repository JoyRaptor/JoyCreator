# Detect as someone really uses it: an hour of small movements, a take in two files, films alike, a full phone, the app
# killed, hundreds of moments deleted at once and put back, and a film that has gone. DetectHardProbe (debug builds) gives the
# app's own recorder and index what the camera's detector would. Throwaway emulator only.
. "$HERE_LIB/lib_app.sh"
adb root >/dev/null 2>&1; settle 5; adb wait-for-device
DB="/data/data/$PKG/databases/digital_forensics.db"
sql() { adb shell "sqlite3 $DB \"$1\"" 2>&1 | tr -d '\r'; }
alive() { adb shell pidof "$PKG" | tr -d '\r'; }
crashes() { adb logcat -d -b crash | grep -c "Process: $PKG"; }          # ours only; a full phone fells others too
keep_crash() { adb logcat -d -b crash > "$OUT/crash_$1.txt"; grep -A14 "Process: $PKG" "$OUT/crash_$1.txt" | head -20; }
verdict() { if [ "$2" = yes ]; then echo "CHECK $1: PASS ($3)"; else echo "CHECK $1: FAIL ($3)"; fi; }
detect() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay detect >/dev/null; settle "${1:-8}"; }
fresh_detect() { adb shell am force-stop "$PKG"; settle 1; launch_app; settle 9; detect "${1:-8}"; }
start_step() { adb logcat -c; adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room detect-hard --es do "$@" >/dev/null; }
step() { # step <seconds> <name> [extras]: runs it and prints its answers
    local most=$1 i; shift
    start_step "$@"
    for i in $(seq 1 "$most"); do
        adb logcat -d -s DetectHard:V | grep -q "done $1" && break
        sleep 1
    done
    adb logcat -d -s DetectHard:V | grep -E "CHECK|night:|fed|done" | sed 's/^.*DetectHard: //' | tr -d '\r'
}

through_intro
detect 6                                             # makes Detect's database
which ffmpeg >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -v error -y -f lavfi -i "testsrc=size=320x180:rate=15:duration=6" -c:v libx264 -profile:v baseline -pix_fmt yuv420p /tmp/take.mp4
APPUID=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
adb push /tmp/take.mp4 /data/local/tmp/take.mp4 >/dev/null
adb shell "mkdir -p /data/data/$PKG/files/seed && cp /data/local/tmp/take.mp4 /data/data/$PKG/files/seed/take.mp4 && chown -R $APPUID:$APPUID /data/data/$PKG/files/seed"
adb logcat -b crash -c

echo "--- a night, two files, films alike"
step 600 night
step 60 split
step 60 cut
step 60 picture
for p in portrait landscape "landscape, half as wide" narrow; do adb pull "/sdcard/Android/data/$PKG/files/TEST $p.jpg" "$OUT/made ${p//,/}.png" >/dev/null 2>&1; done
step 90 twins
fresh_detect
shot night_gallery

echo "--- a full phone"
start_step feed --ei frames 400
settle 2
FREE=$(adb shell df -k /data | tail -1 | awk '{print $4}')
adb shell "fallocate -l $((FREE - 900))K /data/local/tmp/fill.bin"
for k in 1 2 3 4 5 6 7 8; do adb shell "dd if=/dev/zero of=/data/local/tmp/fill$k.bin bs=64k count=20" >/dev/null 2>&1; done
adb shell df -k /data | tail -1
settle 25
verdict "the app stands on a full phone" "$([ -n "$(alive)" ] && [ "$(crashes)" = 0 ] && echo yes)" "$(crashes) crashes"
detect 8; shot full_gallery
verdict "Detect opens on a full phone" "$([ -n "$(alive)" ] && [ "$(crashes)" = 0 ] && echo yes)" "$(crashes) crashes"
keep_crash full
adb shell "rm -f /data/local/tmp/fill*.bin"; settle 3
step 60 feed --ei frames 5
fresh_detect
step 60 kept

echo "--- killed in the middle"
adb logcat -b crash -c
start_step feed
settle 6
adb shell "kill -9 $(alive)"; settle 2
LOST=$(sql "select count(*) from ai_event_snapshot")
sql "delete from ai_event_snapshot where snapshot_uid in (select snapshot_uid from ai_event_snapshot order by captured_epoch_ms desc limit 3)" # as if killed between the picture and its line
adb shell chown "$APPUID:$APPUID" "$DB" "$DB-wal" "$DB-shm" 2>/dev/null
echo "moments' pictures before: $LOST"
adb logcat -c
fresh_detect 25
adb logcat -d | grep "MomentRepair" | tail -5 | cut -c1-200
step 60 kept
verdict "nothing lost by the kill" "$([ "$(sql "select count(*) from ai_event_snapshot")" -ge "$LOST" ] && echo yes)" "$LOST before, $(sql "select count(*) from ai_event_snapshot") after"

echo "--- killed a dozen times, at any instant"
for k in 1 2 3 4 5 6 7 8 9 10 11 12; do
    start_step feed
    sleep "$((2 + k % 3)).$((k * 7 % 10))"
    P=$(alive); [ -n "$P" ] && adb shell "kill -9 $P"
    sleep 1
done
FILES=$(adb shell "find /sdcard/Android/data/$PKG/files/FadCam/Forensics/Snapshots -name '*.jpg' | wc -l" | tr -d '\r')
echo "after the kills: $FILES pictures, $(sql "select count(*) from ai_event_snapshot") listed"
adb logcat -c
fresh_detect 25
adb logcat -d | grep "MomentRepair" | tail -8 | cut -c1-220
step 60 kept

echo "--- hundreds, deleted at once"
step 300 many --ei count 600
adb logcat -c
T0=$(date +%s); fresh_detect 0
wait_for "image_gallery_snapshot" 60 >/dev/null; echo "Detect shown after $(($(date +%s) - T0)) s"
shot many_gallery; dump
ALL=$(sql "select count(*) from ai_event_snapshot")
XY=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "image_gallery_snapshot"); set -- $XY
adb shell input swipe $1 $2 $1 $2 1300; settle 2
tap_text "fab_gallery_batch" >/dev/null 2>&1; settle 3
tap_text "Select all" >/dev/null 2>&1; settle 3
tap_text "fab_gallery_batch" >/dev/null 2>&1; settle 3
tap_text "=Delete" >/dev/null 2>&1 || tap_text "Delete" >/dev/null 2>&1; settle 3
shot many_ask; dump
tap_text "Yes" >/dev/null 2>&1 || tap_text "=Delete" >/dev/null 2>&1 || tap_text "Delete" >/dev/null 2>&1
T0=$(date +%s)
for i in $(seq 1 150); do [ "$(sql "select count(*) from ai_event_snapshot")" = 0 ] && break; sleep 2; done
echo "$ALL deleted in about $(($(date +%s) - T0)) s"
LEFT=$(sql "select count(*) from ai_event_snapshot")
verdict "all of them deleted at once" "$([ "$ALL" -ge 600 ] && [ "$LEFT" = 0 ] && echo yes)" "$ALL, then $LEFT"
settle 6; shot many_deleted; dump many_deleted
verdict "deleted moments leave the screen" "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "image_gallery_snapshot" | grep -q '^0$' && echo yes)" "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "image_gallery_snapshot") still shown"
step 300 back
fresh_detect 15
shot many_back
verdict "put back from Trash, they are in Detect again" "$([ "$(sql "select count(*) from ai_event_snapshot")" = "$ALL" ] && echo yes)" "$(sql "select count(*) from ai_event_snapshot") of $ALL"
verdict "no crash" "$([ "$(crashes)" = 0 ] && echo yes)" "$(crashes)"
adb logcat -d -b crash | head -40 | tee "$OUT/crash.txt" | head -12
echo "script done"
