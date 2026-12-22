# The build BEFORE the fix: the big drawing must fail to save, and a small drawing with lines is saved for the new build to open.
SCRIPT_TIMEOUT=2400
. tools/cloud/emulator/scripts/jb_bigline_common.sh
note9_heap
bench_steps small "manylayers 3 joybrush.softair lines;linecheck small;lineopen small"
adb shell "cat /data/data/$PKG/cache/small.joybrush" > /dev/null
command adb exec-out "cat /data/data/$PKG/cache/small.joybrush" > "$OUT/old-small.joybrush"
ls -l "$OUT/old-small.joybrush"
bench_steps big "manylayers 40 joybrush.softair oneline;saveleave;wait 90000"
