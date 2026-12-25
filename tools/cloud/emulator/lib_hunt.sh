# The paint hunt (PaintHuntBench) on the emulator: hunt <name> <brush ids> [am start extras]. One line a brush in
# $OUT/hunt.txt; the script fails when a brush does. A brush that takes the app down is named and the rest go on.
. "$HERE_LIB/scripts/jb_l2_common.sh"
hunt() {
    local name="$1" brushes="$2"; shift 2
    local log="$OUT/$name-logcat.txt" t=0 r=timeout lc
    adb shell am force-stop "$PKG" >/dev/null 2>&1; adb logcat -G 16M >/dev/null 2>&1; adb logcat -c
    ( command adb logcat -v time JoyBrushPerf:V JoyBrushBench:V JoyBrushMedia:W JoyBrushTiles:W AndroidRuntime:E libc:F DEBUG:F '*:S' > "$log" 2>&1 ) & lc=$!
    adb shell am start -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench paintHunt --es jb_bench_brushes "\"$brushes\"" "$@" >/dev/null
    while [ $t -lt "${HUNT_S:-2100}" ]; do
        sleep 10; t=$((t + 10))
        grep -q "paintHunt TOTAL" "$log" && { r=done; break; }
        grep -qE "FATAL EXCEPTION|Fatal signal" "$log" && { r=crash; sleep 4; break; }
        device_alive || { r="emulator gone"; break; }
    done
    kill $lc 2>/dev/null
    python3 - "$log" "$name" "$r" "$t" <<'PY' | tee -a "$OUT/hunt.txt"
import sys, re, json
log, name, how, t = sys.argv[1:5]
last = None; ok = bad = 0
for l in open(log, encoding='utf-8', errors='replace'):
    m = re.search(r'paintHunt start (\S.*)', l)
    if m: last = m.group(1).strip()
    if '"case":"paintHunt"' in l:
        try: o = json.loads(l[l.index('{'):])
        except Exception: continue
        ok += o['pass']; bad += not o['pass']
        print(f"HUNT {name} {'PASS' if o['pass'] else 'FAIL'} {o['brush']} {o['ms']//1000} s")
        for p in o['problems']: print('   ' + p)
    elif 'paintHunt PROBLEM' in l and how != 'done': print('   (unfinished) ' + l.split('PROBLEM', 1)[1].strip()[:300])
print(f"HUNT {name} ended {how} after {t} s: {ok} pass, {bad} fail" + ('' if how == 'done' else f", in the middle of {last}"))
PY
    [ "$r" = done ] && ! grep -q "HUNT $name FAIL" "$OUT/hunt.txt"
}
