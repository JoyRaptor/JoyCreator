# Owner 12-19: Studio froze 15 s ("not responding") opening a project with a 54-minute raw screen recording.
# A 54-minute fragmented recording (no seek table, a fragment every 2 s, running clock in the picture) in a TEST project:
#   1 first open   the fragment scan is not on the main thread, no ANR, no long main-thread stall; a far seek lands
#   2 reopen       the kept index answers, no scan
#   3 killed copy  the app is killed while the seekable copy is being written: no half copy under the finished name, and the
#                  next open still plays the recording itself
#   4 closed app   with the editor left and the app in the background the copy is finished whole; the next open uses it
# Break test: the same script on a build before the fix (ref joy-creator at 5ab5352da) fails 1 and 2.
. "$HERE_LIB/lib_app.sh"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
NAME="'TEST fmp4_long'"
DATA="/data/data/$PKG"
COPIES="$DATA/files/faditor/remuxed"
FAILS=0
say() { echo "$1"; echo "$1" >> "$OUT/result.txt"; case "$1" in FAIL*) FAILS=$((FAILS + 1));; esac; }
check() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }

command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
REC=/tmp/TEST_long54.mp4
ffmpeg -v error -f lavfi -i "testsrc2=s=640x360:r=15:d=3240" -f lavfi -i "sine=f=330:d=3240" \
    -c:v libx264 -preset ultrafast -b:v 1200k -minrate 1200k -maxrate 1200k -bufsize 2400k -nal-hrd cbr -g 30 -keyint_min 30 -sc_threshold 0 -bf 0 \
    -pix_fmt yuv420p -c:a aac -b:a 96k -movflags frag_keyframe+empty_moov+default_base_moof -y "$REC" || { say "FAIL no test recording"; exit 1; }
say "INFO recording $(stat -c %s "$REC") bytes, $(grep -ao moof "$REC" | wc -l) fragments"
DIR="/sdcard/Android/data/$PKG/files"

through_intro
settle 2
adb shell mkdir -p "$DIR"
ADB_TIMEOUT=600 adb push "$REC" "$DIR/TEST_long54.mp4" | tail -1
adb shell am force-stop "$PKG"; settle 2
adb shell am start -n "$DOOR" -e room studio-new -e name fmp4_long -e video "$DIR/TEST_long54.mp4" >/dev/null
settle 25
for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done
shot made
adb logcat -d > "$OUT/log_0_made.txt"

# open <tag>: a cold open of the project, its log in $OUT/log_<tag>.txt
open_it() {
    adb shell am force-stop "$PKG"; settle 2
    adb logcat -c
    adb shell am start -n "$DOOR" -e room studio -e project fmp4_long >/dev/null
    settle "${2:-20}"
    adb logcat -d -v threadtime > "$OUT/log_$1.txt"
    shot "$1"
}
# scans <tag> main|any: scans of the recording in that log, on the main thread (its thread id is the process id) or anywhere
scans() {
    awk -v only="$2" '/Index scanned,|Index built in |Starting fragment scan/ { if (only == "any" || $3 == $4) n++ } END { print n + 0 }' "$OUT/log_$1.txt"
}
stall() { grep -o "Skipped [0-9]* frames" "$OUT/log_$1.txt" | awk '{ if ($2 > m) m = $2 } END { print m + 0 }'; }
judge_open() {
    local m; m=$(scans "$1" main)
    grep -E "Index scanned|Index kept|Index built in|SeekMapIntercept" "$OUT/log_$1.txt" | head -5
    check "$1: no scan on the main thread ($m)" "$([ "$m" = 0 ] && echo 1)"
    check "$1: no ANR" "$(grep -q "ANR in $PKG" "$OUT/log_$1.txt" && echo 0 || echo 1)"
    say "INFO $1: worst main-thread stall $(stall "$1") frames, $(wc -l < "$OUT/log_$1.txt") log lines"
}

# ── 1 first open ──
adb shell "rm -rf $DATA/cache/fmp4-index"
open_it 1_first
judge_open 1_first
check "1_first: scanned once, off the main thread" "$([ "$(scans 1_first any)" = 1 ] && echo 1)"
dump first
TL=$(python3 -c '
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if n.get("resource-id", "").endswith("editor_timeline_view"): print(*re.findall(r"\d+", n.get("bounds"))); break')
read -r X0 Y0 X1 Y1 <<<"$TL"
say "INFO timeline box $TL"
adb logcat -c
# the overview strip is the timeline's top edge: a tap at 70 % goes far into the recording
tap $(( X0 + (X1 - X0) * 70 / 100 )) $(( Y0 + (Y1 - Y0) * 4 / 100 )); settle 5
shot 1_seek_overview
swipe $(( X0 + (X1 - X0) * 90 / 100 )) $(( (Y0 + Y1) / 2 )) $(( X0 + (X1 - X0) * 10 / 100 )) $(( (Y0 + Y1) / 2 )) 120; settle 5
shot 1_seek_fling
tap_text btn_play_pause >/dev/null; settle 4
shot 1_playing
tap_text btn_play_pause >/dev/null; settle 1
adb logcat -d -v threadtime > "$OUT/log_1_seek.txt"
FAR=$(grep -o "seek() called: position=[0-9]*, timeUs=[0-9]*" "$OUT/log_1_seek.txt" | grep -o "[0-9]*$" | sort -n | tail -1)
check "1_first: a far seek jumps inside the file (${FAR:-none} us)" "$([ "${FAR:-0}" -gt 600000000 ] && echo 1)"

# ── 2 reopen ──
open_it 2_again
judge_open 2_again
check "2_again: no scan at all" "$([ "$(scans 2_again any)" = 0 ] && echo 1)"
check "2_again: opened from the kept index" "$(grep -q "Index kept from before" "$OUT/log_2_again.txt" && echo 1)"

# ── 3 the copy killed half-way (it starts 2 minutes after the open) ──
K=$(ADB_TIMEOUT=240 adb shell "i=0; while [ \$i -lt 900 ]; do if ls $COPIES/*.part.mp4 >/dev/null 2>&1; then sleep 0.3; am force-stop $PKG; echo killed; break; fi; i=\$((i+1)); sleep 0.2; done")
settle 2
L=$(adb shell "ls -l $COPIES" | tr -d '\r'); echo "$L"
check "3_killed: killed while the copy was being written ($K)" "$(echo "$L" | grep -q "part.mp4" && echo 1)"
check "3_killed: nothing under the finished name" "$(echo "$L" | grep "\.mp4" | grep -qv "part.mp4" && echo 0 || echo 1)"
open_it 3_after_kill
judge_open 3_after_kill
check "3_after_kill: plays the recording itself" "$(grep -q "Index kept from before" "$OUT/log_3_after_kill.txt" && echo 1)"

# ── 4 editor left, app in the background ──
key KEYCODE_BACK; settle 2; key KEYCODE_BACK; settle 1; key KEYCODE_HOME
for i in $(seq 100); do
    L=$(adb shell "ls -l $COPIES" | tr -d '\r')
    echo "$L" | grep "\.mp4" | grep -qv "part.mp4" && break
    sleep 3
done
echo "$L"
SIZE=$(echo "$L" | grep "\.mp4" | grep -v "part.mp4" | awk '{ print $5 }' | head -1)
check "4_copy: finished with the editor closed (${SIZE:-0} bytes)" "$([ "${SIZE:-0}" -gt $(( $(stat -c %s "$REC") * 9 / 10 )) ] && echo 1)"
open_it 4_from_copy
check "4_from_copy: no fragment index needed" "$(grep -qE "Index kept|Index scanned|Index built in" "$OUT/log_4_from_copy.txt" && echo 0 || echo 1)"
check "4_from_copy: no ANR, no crash" "$(grep -qE "ANR in $PKG|FATAL EXCEPTION" "$OUT/log_4_from_copy.txt" && echo 0 || echo 1)"
tap_text btn_play_pause >/dev/null; settle 3; shot 4_playing

adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "$NAME" >/dev/null; settle 4
say "$([ "$FAILS" = 0 ] && echo "ALL PASS" || echo "$FAILS FAILED")"
exit "$([ "$FAILS" = 0 ] && echo 0 || echo 1)"
