# PAP-c: every paper's grey picture as Android reads it against the PC's reading of the same file, a person's own paper with a
# grey JPEG height, and a drawing on each saved, opened and exported. Bench step `papers`; the PC's side is paper_check.py.
python3 -c "import PIL, numpy" 2>/dev/null || python3 -m pip install -q pillow numpy >/dev/null 2>&1 || true
P="$OUT/papers"
python3 "$HERE_LIB/paper_check.py" make "$P" || exit 1
adb shell "svc power stayon true; settings put system screen_off_timeout 1800000"
adb shell rm -rf /data/local/tmp/papers; adb push "$P" /data/local/tmp/papers >/dev/null
adb shell chmod -R a+rX /data/local/tmp/papers
adb shell "run-as $PKG mkdir -p files/bench-papers && run-as $PKG cp /data/local/tmp/papers/mine_height.jpg /data/local/tmp/papers/Mine.paper.json files/bench-papers/"
DIR=$(adb shell run-as "$PKG" pwd | tr -d '\r')
adb logcat -G 4M; adb logcat -c
adb shell "am start -n $PKG/com.fadcam.joybrush.JoyBrushBenchActivity --es jb_bench band0 --es jb_bench_brushes joybrush.ink --ei jb_bench_runs 1 --es jb_bench_then 'wait 3000;papers $DIR/files/bench-papers'" >/dev/null
SHOWN=0
for i in $(seq 1 120); do
    sleep 3
    adb logcat -d -s JoyBrushPerf:I > "$OUT/bench_log.txt"
    N=$(grep -c "opened again on" "$OUT/bench_log.txt")
    [ "$N" -gt "$SHOWN" ] && { SHOWN=$N; shot "opened_$N"; }
    grep -q "papers: DONE" "$OUT/bench_log.txt" && break
    adb shell pidof "$PKG" >/dev/null || { echo "the app is gone"; break; }
done
adb logcat -d -b crash | grep -A12 "FATAL EXCEPTION" | head -30
grep "papers:" "$OUT/bench_log.txt" | grep -v " read " | sed 's/.*then: //'
for f in jpeg.grey shipped.png own.png; do adb exec-out run-as "$PKG" cat "cache/papers/$f" > "$P/$f"; done
python3 "$HERE_LIB/paper_check.py" check "$OUT/bench_log.txt" "$P"
