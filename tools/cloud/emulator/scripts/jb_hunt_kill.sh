# Paint hunt, the kill (12-24): Home with the paint still wet and Android ends the app; then ended again in the middle of the
# next stroke. Opened again each time, the drawing must hold the paint (pencil and oil: exactly; watercolour runs on, so its
# count). The emulator can take seconds to draw one stroke, so the walk waits for it, and for the save Home asks for.
# limit: 2400
# The room is the real one on a file of its own (jb_bench_life).
. "$HERE_LIB/scripts/jb_l2_common.sh"
l2_big_heap
A="$PKG/com.fadcam.joybrush.JoyBrushBenchActivity"; LOG="$OUT/kill-logcat.txt"; bad=0
adb logcat -G 16M; adb logcat -c
( command adb logcat -v time JoyBrushPerf:V JoyBrushBench:V JoyBrushSave:V JoyBrushMedia:W AndroidRuntime:E '*:S' > "$LOG" 2>&1 ) & lc=$!
mark() { wc -l < "$LOG"; }
seen() { local i; for i in $(seq 1 "$3"); do tail -n +"$(( $1 + 1 ))" "$LOG" | grep -qE "$2" && return 0; sleep 1; done; echo "   waited $3 s for: $2"; return 1; }
digest() { tail -n +"$(( $1 + 1 ))" "$LOG" | grep "life: digest $2" | tail -1 | sed 's/.*digest [a-z]*: //' | tr -d '\r'; }
open_again() {   # -> what the drawing holds, opened after the kill
    local m; m=$(mark)
    adb shell am start -n "$A" --es jb_bench lifeOpen --es jb_bench_life hunt --ez jb_bench_life_keep true --ez jb_wet_sheet "$1" --es jb_bench_then "\"wait 1500;digest reopened\"" --el jb_hold_ms 60000 >/dev/null
    seen "$m" "life: digest reopened" 120; digest "$m" reopened
}
one() {   # one <brush> <wet sheet>
    local b="$1" sheet="$2" m before again third
    adb shell am force-stop "$PKG"; m=$(mark)
    adb shell am start -n "$A" --es jb_bench band3 --es jb_bench_brushes "\"$b\"" --ei jb_bench_runs 1 --es jb_bench_life hunt --ez jb_wet_sheet "$sheet" --es jb_bench_then "\"digest painted\"" --el jb_hold_ms 60000 >/dev/null
    seen "$m" "life: digest painted" 180 || { echo "KILL FAIL $b sheet=$sheet: the stroke was not painted"; bad=1; return; }
    before=$(digest "$m" painted)
    m=$(mark); key 3; seen "$m" "working save" 60 || echo "   no save seen a minute after Home"
    adb shell am kill "$PKG"; sleep 1; adb shell am force-stop "$PKG"
    again=$(open_again "$sheet" | tail -1)
    adb shell am force-stop "$PKG"; m=$(mark)
    adb shell am start -n "$A" --es jb_bench band6 --ez jb_bench_clear false --es jb_bench_brushes "\"$b\"" --ei jb_bench_runs 1 --es jb_bench_life hunt --ez jb_bench_life_keep true --ez jb_wet_sheet "$sheet" --el jb_hold_ms 60000 >/dev/null
    seen "$m" "pen down: band6" 90; sleep 0.7; adb shell am force-stop "$PKG"
    third=$(open_again "$sheet" | tail -1)
    local v=PASS
    case "$again" in ""|"0 picture"*) v=FAIL;; esac
    case "$b" in media:wet:*) [ "${third%% *}" -ge "${again%% *}" ] 2>/dev/null || v=FAIL;; *) [ "$again" = "$before" ] && [ "$third" = "$again" ] || v=FAIL;; esac
    [ $v = PASS ] || bad=1
    echo "KILL $v $b sheet=$sheet"; printf '   painted:  %s\n   killed:   %s\n   mid-pen:  %s\n' "$before" "$again" "$third"
}
for b in "media:wet:Round" "media:wet:Wash" "media:wet:Mop" "media:wet:Bloom" "media:wet:Granulating wash" "media:wet:Dry brush"; do one "$b" false; one "$b" true; done | tee "$OUT/kill.txt"
for b in "media:paste:Oil round" "media:paste:Impasto flat" "media:paste:Palette knife 1" "media:paste:Palette knife 3" "media:paste:Wet bristles" "media:dry:2B" "media:dry:Proto Pencil"; do one "$b" false; done | tee -a "$OUT/kill.txt"
kill $lc 2>/dev/null
grep -A12 "FATAL EXCEPTION" "$LOG" | head -20
! grep -q "KILL FAIL" "$OUT/kill.txt"
