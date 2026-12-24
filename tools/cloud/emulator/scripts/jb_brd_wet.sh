# Two looks on the small phone (run on phonelow). BRD-chips / BRD-sheet: a new animation board stands clear of the tool
# strip, and the export sheet is not over the boards' bars. ATL-f: what the wet sheet takes there, Detailed and Fast.
. "$HERE_LIB/lib_owed.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
say "STEP memory $(adb shell cat /proc/meminfo | grep -m1 MemTotal | tr -s ' ' | tr -d '\r'), heap $(adb shell getprop dalvik.vm.heapsize | tr -d '\r')"
through_intro; settle 3
choose_folder || say "STEP choose_folder stopped early"
settle 3
for kind in animation sprite; do
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_new_kind $kind --es jb_ratio 4:3 >/dev/null
    settle 20; shot "01_${kind}_board"
    tap_text "Joybot" >/dev/null || say "STEP no Joybot"; settle 4; tap_text "Files:" >/dev/null || tap_text "Files" >/dev/null; settle 3
    tap_text "Export…" >/dev/null || say "STEP no Export row"; settle 4; tap_text "Choose a format" >/dev/null; settle 4; shot "02_${kind}_sheet"
    key 4; settle 4; shot "03_${kind}_sheet_closed"
    adb shell am force-stop "$PKG"; settle 3
done
for long in 1376 992; do
    adb shell am force-stop "$PKG" >/dev/null 2>&1; adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench scribble \
        --es jb_bench_brushes "media:wet:Round" --ei jb_bench_runs 1 --ez jb_wet_sheet true --ei jb_sheet_long $long >/dev/null
    for i in $(seq 1 90); do sleep 5; adb logcat -d | grep -qE "JoyBrush(Perf|Bench)\s*(\(\s*[0-9]+\))?:? .*done|FATAL EXCEPTION" && break; done
    say "SHEET long=$long: $(adb logcat -d | grep -E 'sheet (made|memory)|no graphics memory|FATAL EXCEPTION' | sed 's/.*: sheet/sheet/' | head -4 | tr '\n' ' ')"
    say "APP long=$long: $(adb shell dumpsys meminfo "$PKG" | grep -E '^ *(TOTAL PSS|TOTAL:|Graphics|GL mtrack|EGL mtrack)' | tr -s ' ' | tr '\n' ' ' | tr -d '\r')"
    adb logcat -d > "$OUT/wet_$long-logcat.txt"; shot "04_wet_$long"
done
say "DONE brd_wet"
