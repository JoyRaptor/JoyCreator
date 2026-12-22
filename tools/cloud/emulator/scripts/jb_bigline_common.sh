# Big drawings with editable lines (jb-checks, 12-22): a 40-layer painted drawing with a line could not be saved on leaving.
# The app's heap is held to the Note 9's 512 MB.
# 192 MB and 16 layers: the same squeeze as 40 layers in the Note 9's 512 (an emulator paints a layer in 25 s).
small_heap() {
    adb shell "setprop dalvik.vm.heapgrowthlimit 192m; setprop dalvik.vm.heapsize 192m; setprop sys.boot_completed 0; stop; start"
    local i
    for i in $(seq 1 60); do
        [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break
        sleep 3
    done
    sleep 20
    adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
    adb shell wm dismiss-keyguard; adb shell input keyevent 82; sleep 3
    echo "heap growth limit now $(adb shell getprop dalvik.vm.heapgrowthlimit | tr -d '\r')"
}

# run NAME STEPS: the bench does STEPS, then "linecheck end" marks that every step before it has had its time.
bench_steps() {
    local name="$1" steps="$2" log="$OUT/$1-logcat.txt"
    adb shell am force-stop "$PKG" >/dev/null 2>&1
    adb logcat -G 16M >/dev/null 2>&1 || true
    adb logcat -c
    ( command adb logcat -v time JoyBrushPerf:V JoyBrushSave:V PowerManagerService:I ActivityManager:I AndroidRuntime:E '*:S' > "$log" 2>&1 ) &
    local lc=$!
    adb shell "am start -n $PKG/com.fadcam.joybrush.JoyBrushBenchActivity --es jb_bench band0 --es jb_bench_brushes joybrush.ink --ei jb_bench_runs 1 --es jb_bench_then 'wait 3000;$steps;wait 1000;cover end'" >/dev/null
    local t=0
    while [ $t -lt 1100 ]; do
        sleep 10; t=$((t + 10))
        grep -qE "then: cover needs|FATAL EXCEPTION|Fatal signal" "$log" && break
        adb shell pidof "$PKG" >/dev/null 2>&1 || { sleep 5; adb shell pidof "$PKG" >/dev/null 2>&1 || break; }
    done
    kill $lc 2>/dev/null
    echo "$name ended after $t s"
    grep -E "then: (manylayers|saveleave|linecheck|lineopen)|FATAL|OutOfMemory" "$log" | sed 's/^.*): //' | tee "$OUT/$name-lines.txt"
}
