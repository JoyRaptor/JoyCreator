# A 15 minute film (three parts) while things go wrong: the export's process killed twice, the phone full halfway, then low
# battery, battery saver, heat, a call, the screen off and another app in front. The person is told, and nothing made is lost.
# One walk each (export_killed, export_killed_thrice, export_fills_up, export_busy_phone): together they outlast a run.
. "$HERE_LIB/lib_edge_studio.sh"
through_intro; settle 2
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
[ -s $M/long.mp4 ] || ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=320x180:rate=6 -f lavfi -i sine=frequency=440 -t 900 -c:v libx264 -preset ultrafast -g 12 -crf 30 -pix_fmt yuv420p -c:a aac -b:a 64k $M/long.mp4
six='{"clips":[c("long",150000,i,inPointMs=150000*i,outPointMs=150000*(i+1),sourceDurationMs=900000) for i in range(6)]}'
P=""; CH=files/faditor/chunks
in_app() { adb shell "run-as $PKG sh -c '$1'" 2>/dev/null | tr -d '\r'; }
parts() { in_app "ls $CH/$P 2>/dev/null" | grep "^part_" | grep -vc writing; }
stamps() { in_app "stat -c %n:%Y $CH/$P/part_* 2>/dev/null" | grep -v writing | sort; }
going() { adb shell "ps -A -o PID,NAME" | tr -d '\r' | awk -v n="$PKG:export" '$2==n{print $1}'; }
notes() { adb shell dumpsys notification --noredact | tr -d '\r' | grep -oE "android\.(title|text)=String \([^)]*\)" | grep -iE "export|video|left|room|space|carr|Joy Creator|%" | grep -v "Storage space running out"; }   # not Android's own warning
# Android lets run-as send this signal and not -9; the process dies of either without a word
kill_export() {
    local old i; old=$(going); [ -n "$old" ] || { say "FAIL $1: no export was running to kill"; return 1; }
    in_app "kill -15 $old"; for i in $(seq 1 20); do [ "$(going)" != "$old" ] && return 0; sleep 0.5; done
    say "FAIL $1: the process did not die"; return 1
}
# the emulator's build has no ffmpeg, which joins the parts: all of them made, kept and handed to the join is as far as it gets
made() { [ "$(ledger)" = completed ] || adb logcat -d | grep -q "CHUNK joining 3 of 3"; }
ledger() { in_app "cat shared_prefs/faditor_export.xml" | grep -oE "last_export_status\">[a-z]*" | cut -d'>' -f2; }
start_export() {   # <project>: from the editor, then Home
    P=$1; open_studio $P; settle 4
    for l in "Got it" "Not now" "Skip"; do tap_text "=$l" >/dev/null 2>&1; done
    begun() { [ -n "$(ledger)$(in_app "ls $CH/$P 2>/dev/null")" ]; }
    local i; for i in 1 2 3 4; do
        tap_text btn_export >/dev/null 2>&1 || tap 953 47; settle 4
        # Joybot moves in this window, so its words are not always readable: then the button's own place is pressed
        tap_text "Export now" || tap 622 1907; settle 6; begun && break
        tap 622 1907; settle 6; begun && break
    done
    begun || { shot "$1_not_begun"; say "FAIL $1: the export never began"; }
    see "$1_started"; key 3
}
wait_parts() { local i; for i in $(seq 1 200); do [ "$(parts)" -ge "$1" ] && return 0; sleep 3; done; echo "no $1 parts: $(parts)"; return 1; }
wait_end() { local i; for i in $(seq 1 "${1:-300}"); do [ -n "$(ledger)" ] && [ "$(ledger)" != "$2" ] && return 0; sleep 3; done; echo "no end; notices: $(notes)"; return 1; }
forget() { adb shell am force-stop $PKG; in_app "rm -f shared_prefs/faditor_export.xml"; adb shell cmd notification cancel_all >/dev/null 2>&1; }
length() {   # seconds of the newest exported film, wherever it landed
    local f; f=$(adb shell "find /sdcard -name '*$1*.mp4' -newer /data/local/tmp/TEST_mark 2>/dev/null; run-as $PKG find files cache -name '*$1*.mp4' 2>/dev/null" | tr -d '\r' | grep -v "projects/" | tail -1); echo "film: $f" >&2
    case "$f" in /*) adb pull "$f" /tmp/out.mp4 >/dev/null;; ?*) adb exec-out run-as $PKG cat "$f" > /tmp/out.mp4;; esac
    ffprobe -v error -show_entries format=duration -of csv=p=0 /tmp/out.mp4 | cut -d. -f1
}
long_film() {   # <id> [quality]
    proj $1 "$six"; sed -i "s/\"HIGH\"/\"${2:-LOW}\"/" /tmp/edge_p.json
    adb push /tmp/edge_p.json /data/local/tmp/edge_p.json >/dev/null; in_app "cp /data/local/tmp/edge_p.json files/faditor/projects/$1/project.json"
}
adb shell touch /data/local/tmp/TEST_mark

if [ "$ONLY" = killed ]; then
echo "=== a small picture at the best quality does not ask for gigabytes"
long_film TEST-small HIGH; start_export TEST-small
[ -n "$(going)" ] && [ -z "$(ledger)" ] && r=1 || r=0; yes_no "small film: it starts" $r
forget
echo "=== the process is killed after the first part, with the person elsewhere"
long_film TEST-killed; start_export TEST-killed
wait_parts 1; before=$(stamps); echo "$before"
kill_export killed; sleep 3; echo "right after: process '$(going)'"
for i in $(seq 1 30); do [ -n "$(going)" ] && break; sleep 2; done
adb shell cmd statusbar expand-notifications; sleep 2; shot killed_notice; notes | tee "$OUT/killed_notes.txt"; adb shell cmd statusbar collapse
[ -s "$OUT/killed_notes.txt" ] && r=1 || r=0; yes_no "killed: the person sees a notice, not silence" $r
[ -n "$(going)" ] && r=1 || r=0; yes_no "killed: it carries on by itself" $r
if [ $r = 1 ]; then
    wait_end 300; made && r=1 || r=0; yes_no "killed: every part is made and joined" $r
    first=$(echo "$before" | head -1); stamps | grep -qF "$first" && r=1 || r=0; yes_no "killed: the part already made is kept" $r
    [ "$(ledger)" = completed ] && { l=$(length killed); [ "${l:-0}" -ge 898 ] && [ "$l" -le 902 ] && r=1 || r=0; yes_no "killed: the film is whole (${l:-none} s of 900)" $r; }
fi
calm killed

fi
if [ "$ONLY" = thrice ]; then
echo "=== killed again and again: it stops trying and says so"
forget; long_film TEST-twice; start_export TEST-twice; wait_parts 1
for k in 1 2 3; do kill_export "kill $k"; for i in $(seq 1 45); do [ -n "$(going)" ] && [ -n "$(notes | grep %)" ] && break; sleep 2; done; sleep 5; done
[ -n "$(notes | grep %)" ] && r=0 || r=1; yes_no "killed three times: it is not still trying" $r
notes | tee "$OUT/twice_notes.txt"; grep -qiE "stopped|did not finish" "$OUT/twice_notes.txt" && r=1 || r=0; yes_no "killed three times: the notice says it stopped" $r
open_studio TEST-twice; settle 6; see twice_back
has "Retry" && r=1 || r=0; yes_no "killed three times: the editor offers to go on" $r

fi
if [ "$ONLY" = fills ]; then
echo "=== the phone fills up halfway"
forget; long_film TEST-fills; start_export TEST-fills; wait_parts 1; before=$(stamps)
FREE=$(adb shell df /data | tail -1 | awk '{print $4}')
# filled as the app's own user: shell may also use the last bit Android keeps back from apps
in_app "fallocate -l $(( (FREE - 12000) * 1024 )) files/TEST_fill"; adb shell df /data | tail -1
wait_end 100; adb shell cmd statusbar expand-notifications; sleep 2; shot fills_notice; adb shell cmd statusbar collapse; notes | tee "$OUT/fills_notes.txt"
grep -qiE "room|space" "$OUT/fills_notes.txt" && r=1 || r=0; yes_no "full: the notice says the phone ran out of room" $r
grep -qiE "Part [0-9]|Muxer|Exception|codec" "$OUT/fills_notes.txt" && r=0 || r=1; yes_no "full: no engine words in the notice" $r
in_app "rm -f files/TEST_fill"; settle 2
# room for the parts still to make and the film, but not for the whole export again
open_studio TEST-fills; settle 6; see fills_back
has "Retry" && r=1 || r=0; yes_no "full: the editor offers Retry" $r
FREE=$(adb shell df /data | tail -1 | awk '{print $4}'); in_app "fallocate -l $(( (FREE - 700000) * 1024 )) files/TEST_fill"; adb shell df /data | tail -1
adb logcat -d > "$OUT/logcat_full.txt"; adb logcat -c; in_app "rm -f shared_prefs/faditor_export.xml"; tap_text "Retry" >/dev/null 2>&1; settle 8; see fills_again; key 3
wait_end 300; made && r=1 || r=0; yes_no "full: with 700 MB freed every part is made and joined" $r
first=$(echo "$before" | head -1); [ -n "$first" ] && stamps | grep -qF "$first" && r=1 || r=0; yes_no "full: the part already made is kept" $r
in_app "rm -f files/TEST_fill"; calm full

fi
if [ "$ONLY" = busy ]; then
echo "=== low battery, battery saver, heat, a call, the screen off, another app in front"
forget; long_film TEST-busy; start_export TEST-busy
adb shell am start -a android.settings.SETTINGS >/dev/null; : > "$OUT/busy_said.txt"
adb shell dumpsys battery unplug; adb shell dumpsys battery set level 4; adb shell settings put global low_power 1; adb shell cmd thermalservice override-status 4
t0=$(date +%s); did=0
while [ $(( $(date +%s) - t0 )) -lt 900 ]; do
    e=$(( $(date +%s) - t0 ))
    echo "${e}s parts=$(parts) $(notes | grep % | head -1)" >> "$OUT/busy_said.txt"
    [ $did = 0 ] && [ $e -gt 20 ] && { adb emu gsm call 5551234; did=1; sleep 4; shot busy_call; adb shell input keyevent 5; }
    [ $did = 1 ] && [ $e -gt 45 ] && { adb emu gsm cancel 5551234; did=2; }
    [ $did = 2 ] && [ $e -gt 55 ] && { key 223; did=3; }
    [ -n "$(ledger)" ] && break; sleep 5
done
adb shell cmd thermalservice reset; adb shell settings put global low_power 0; adb shell dumpsys battery reset; key 224; adb shell wm dismiss-keyguard
cat "$OUT/busy_said.txt"
made && r=1 || r=0; yes_no "busy phone: every part is made and joined ($e s)" $r
[ "$(ledger)" = completed ] && { l=$(length busy); [ "${l:-0}" -ge 898 ] && [ "$l" -le 902 ] && r=1 || r=0; yes_no "busy phone: the film is whole (${l:-none} s of 900)" $r; }
n=$(grep -cE " [0-9]*%" "$OUT/busy_said.txt"); k=$(grep -c "left" "$OUT/busy_said.txt"); echo "$k of $n looks said how long is left"
[ "$n" -gt 0 ] && [ $(( k * 10 )) -ge $(( n * 7 )) ] && r=1 || r=0; yes_no "busy phone: how long is left is on the notice" $r
calm busy
fi
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
