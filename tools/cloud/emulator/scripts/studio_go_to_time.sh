# The Move panel's "go to time" box takes a time as people type it, and an unreadable one leaves the playhead alone.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-time '{"clips":[c("wide",4000,i) for i in range(6)]}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
fresh() { adb shell rm -f /sdcard/ui.xml; dump "$1"; }
open_studio TEST-time
for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done
for i in 1 2 3 4; do has "=open_with" && break; swipe 918 2120 300 2120 300; settle 2; done   # Move is further along the strip
tap_text =open_with >/dev/null 2>&1; settle 3; see panel
has move_go && r=1 || r=0; yes_no "the Move panel is open" $r
# go <typed> <expected ms> <what>: type it, press the green arrow, read the panel's own clock
go() {
    tap_text move_target_input >/dev/null 2>&1; settle 1
    adb shell input keyevent 123; for i in $(seq 1 14); do adb shell input keyevent 67; done
    adb shell input text "$1"; settle 1; fresh typed
    tap_text move_go >/dev/null 2>&1; [ -n "${4:-}" ] && { shot "$4"; sleep 1; shot "${4}_b"; sleep 1; shot "${4}_c"; }; settle 2; fresh went
    local at; at=$(python3 - /tmp/ui.xml <<'PY'
import re, sys
s = open(sys.argv[1], encoding="utf-8").read()
m = [n for n in re.findall(r"<node[^>]*>", s) if "move_position_timestamp" in n]
t = re.search(r'text="(\d+):(\d+):(\d+)\.(\d+)"', m[0]) if m else None
print(sum(int(a) * b for a, b in zip(t.groups(), (3600000, 60000, 1000, 1))) if t else -99999)
PY
)
    local d=$((at - $2)); [ $d -lt 0 ] && d=$((-d))
    [ $d -le 40 ] && r=1 || r=0; yes_no "typed $1: at $at ms, $3" $r
}
go 5 5000 "five seconds"
go .5 500 "half a second"
go 12.5 12500 "twelve and a half"
go 0:12.5 12500 "twelve and a half"
go 0:00:07 7000 "h:mm:ss"
go 90f 3000 "90 frames"
go abc 3000 "unreadable: stays where it was" unreadable_message
go 5:x 3000 "unreadable: stays where it was"
calm "go to time"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
