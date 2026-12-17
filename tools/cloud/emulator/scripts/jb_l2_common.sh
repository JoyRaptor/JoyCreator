# L2 (JoyBrush watercolour atlas parity), helper for the jb_l2_* scripts: runs mediaAtlasLedgerProbe once with the extras
# in L2_EXTRAS, waits for the bench's "done", and writes the report to $OUT/$L2_NAME-report.json plus a one-line summary.
# Software GL on the emulator: the probe compares runs with each other, so the GPU only has to repeat itself.
# The emulator image can boot giving an app 16 MB (emulator.yml notes it); the probe then dies of memory (run 49940479813).
# Give it what a phone has, once per boot (as kbd_brush_chat_common.sh big_heap does).
l2_big_heap() {
    local lim; lim=$(adb shell getprop dalvik.vm.heapgrowthlimit | tr -d '\r')
    case "$lim" in 384m|512m) return 0;; esac
    echo "heap growth limit '$lim': raising it to 384m"
    adb shell "setprop dalvik.vm.heapgrowthlimit 384m; setprop dalvik.vm.heapsize 512m; setprop sys.boot_completed 0; stop; start"
    local i
    for i in $(seq 1 60); do
        [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break
        sleep 3
    done
    sleep 15
    adb shell wm dismiss-keyguard; adb shell input keyevent 82; sleep 3
    echo "heap growth limit now $(adb shell getprop dalvik.vm.heapgrowthlimit | tr -d '\r')"
}

l2_run() {
    local name="$1"; shift
    l2_big_heap
    local log="$OUT/$name-logcat.txt"
    adb shell am force-stop "$PKG" >/dev/null 2>&1
    adb logcat -G 16M >/dev/null 2>&1 || true
    adb logcat -c
    ( command adb logcat -v time JoyBrushPerf:V JoyBrushBench:V AndroidRuntime:E '*:S' > "$log" 2>&1 ) &
    local lc=$!
    adb shell am start -n "$PKG/com.fadcam.joybrush.JoyBrushBenchActivity" --es jb_bench mediaAtlasLedgerProbe \
        --es jb_bench_brushes "media:wet:Round" --ei jb_bench_runs 1 "$@" >/dev/null
    local t=0 r=timeout
    while [ $t -lt "${L2_WAIT_S:-1080}" ]; do
        sleep 10; t=$((t + 10))
        if grep -qE "JoyBrushPerf\(\s*[0-9]+\):\s*done" "$log"; then r=done; sleep 2; break; fi
        if grep -qE "FATAL EXCEPTION|Fatal signal" "$log"; then r=crash; sleep 3; break; fi
    done
    kill $lc 2>/dev/null
    echo "$name ended: $r after $t s"
    python3 - "$log" "$OUT/$name-report.json" "$name" "$r" <<'PY'
import sys, re, json, base64
log, out, name, how = sys.argv[1:5]
lines = open(log, encoding='utf-8', errors='replace').read().splitlines()
chunks = []
for l in lines:
    if 'recordedProbeChunk' in l and '{' in l:
        try: chunks.append(json.loads(l[l.index('{'):]))
        except Exception: pass
txt = None
if chunks:
    chunks.sort(key=lambda c: c.get('part', 0))
    txt = b''.join(base64.b64decode(c['dataBase64']) for c in chunks).decode('utf-8')
else:
    for l in reversed(lines):
        if '"probe":"mediaAtlasLedgerA2"' in l: txt = l[l.index('{'):]; break
if not txt:
    print(f"L2 {name}: FAIL no report (ended {how})"); sys.exit(0)
open(out, 'w').write(txt)
o = json.loads(txt); sq = o.get('squeezed', {})
print(f"L2 {name}: parityProved={o.get('parityProved')} pass={o.get('pass')} differing={o.get('differingTiles')} "
      f"roomyAgain={o.get('roomyAgainDiffering')} parked={sq.get('parkedTotal')} evictions={sq.get('evictions')} "
      f"frames={o.get('roomy',{}).get('frames')}/{sq.get('frames')} error={o.get('error')} failReasons={o.get('failReasons')}")
print(f"L2 {name}: leavings={json.dumps(o.get('leavings'))}")
pd = o.get('pixelDiff') or {}
print(f"L2 {name}: pixelDiff look max={pd.get('look',{}).get('max')} mean={pd.get('look',{}).get('mean')}")
PY
}
