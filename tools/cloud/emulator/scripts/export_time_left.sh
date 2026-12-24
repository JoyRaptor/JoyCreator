# The export screen: the percentage once, one readable line with the time left once it is real, never "0s", no clip count
# or MB. The notification says the same. Pictures while it runs, and every wording the notification had.
. "$HERE_LIB/lib_edge_studio.sh"
ORIG_SCALE=$(adb shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r')
trap 'adb shell settings put global animator_duration_scale "${ORIG_SCALE:-0}"' EXIT
through_intro; settle 2
ffmpeg -loglevel error -y -f lavfi -i smptehdbars=size=1280x720:rate=30 -t 6 -c:v libx264 -preset ultrafast -pix_fmt yuv420p $M/long.mp4
proj TEST-left '{"clips":[c("long",6000)],"textOverlays":[t(0,"TITLE",0.3,endMs=6000)]}'
open_studio TEST-left; settle 6
for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done
tap_text btn_export >/dev/null 2>&1 || tap 953 47; settle 3
adb shell settings put global animator_duration_scale 1
tap_text "Export Now" >/dev/null 2>&1 || { [ "$(adb shell wm size | tail -1 | tr -d '\r' | grep -c 2560)" = 1 ] && tap 1336 1420; }   # Joybot moving in the tablet's sheet keeps it from being read
: > "$OUT/said.txt"; : > "$OUT/screen.txt"
note() { adb shell dumpsys notification --noredact | tr -d '\r' | grep -oE "android.text=String \((Exporting|Export)[^)]*\)" | head -1; }
start=$(date +%s); k=0
while [ $(( $(date +%s) - start )) -lt 420 ]; do
    n=$(note); [ -n "$n" ] && echo "$(( $(date +%s) - start ))s $n" >> "$OUT/said.txt"
    k=$((k+1)); [ $k -le 40 ] && [ $((k % 2)) = 1 ] && shot "left_$(printf %02d $k)"
    if [ $((k % 3)) = 0 ]; then
        adb shell settings put global animator_duration_scale 0
        dump >/dev/null 2>&1; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml > /tmp/now.txt; cat /tmp/now.txt >> "$OUT/screen.txt"
        adb shell settings put global animator_duration_scale 1
        grep -q "Done" /tmp/now.txt && break
    fi
    sleep 1
done
settle 2; shot left_done
echo "--- the notification"; cut -d' ' -f2- "$OUT/said.txt" | sort | uniq -c | head -60
echo "--- the screen"; grep -iE "left|%|clip|MB|Exporting|Final|estim" "$OUT/screen.txt" | sort | uniq -c | head -60
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
grep -q "left" "$OUT/said.txt" && r=1 || r=0; yes_no "the notification says how long is left" $r
grep -qE "[^0-9]0s|MB|≈|Compositing" "$OUT/said.txt" && r=0 || r=1; yes_no "the notification has no 0s, MB or clip count" $r
grep -qE "seconds left|minutes? left" "$OUT/screen.txt" && r=1 || r=0; yes_no "the screen says how long is left" $r
grep -qE "Exporting… [0-9]|MB written|Clip ≈|Estimated|H\.264" "$OUT/screen.txt" && r=0 || r=1; yes_no "the screen has the percentage once, no clips or MB" $r
grep -q "Done" "$OUT/screen.txt" && r=1 || r=0; yes_no "the export finished" $r
calm "the whole walk"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
