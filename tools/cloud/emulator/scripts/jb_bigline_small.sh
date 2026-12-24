# A small drawing with lines: saved, reopened, the same. The saved file is kept for the other build to open.
. tools/cloud/emulator/scripts/jb_bigline_common.sh
small_heap
bench_steps small "manylayers 3 joybrush.softair lines;linecheck small;lineopen small"
command adb exec-out "cat /data/data/$PKG/cache/small.joybrush" > "$OUT/small.joybrush"
ls -l "$OUT/small.joybrush"
if [ -s tools/cloud/emulator/assets/bigline-old-small.joybrush ]; then
    command adb push tools/cloud/emulator/assets/bigline-old-small.joybrush /data/local/tmp/old-small.joybrush >/dev/null
    owner=$(adb shell stat -c %U "/data/data/$PKG" | tr -d '\r')
    adb shell "cp /data/local/tmp/old-small.joybrush /data/data/$PKG/cache/old-small.joybrush; chown $owner:$owner /data/data/$PKG/cache/old-small.joybrush; restorecon /data/data/$PKG/cache/old-small.joybrush"
    bench_steps oldsmall "lineopen old-small"
fi
