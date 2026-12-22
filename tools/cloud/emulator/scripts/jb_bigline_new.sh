# The build WITH the fix: the big drawing saves, reopens with its layers and line, and saves again; a small drawing with lines,
# saved by this build and by the one before, reopens the same.
. tools/cloud/emulator/scripts/jb_bigline_common.sh
note9_heap
bench_steps small "manylayers 3 joybrush.softair lines;linecheck small;lineopen small"
if [ -s tools/cloud/emulator/assets/bigline-old-small.joybrush ]; then
    command adb push tools/cloud/emulator/assets/bigline-old-small.joybrush /data/local/tmp/old-small.joybrush >/dev/null
    owner=$(adb shell stat -c %U "/data/data/$PKG" | tr -d '\r')
    adb shell "cp /data/local/tmp/old-small.joybrush /data/data/$PKG/cache/old-small.joybrush; chown $owner:$owner /data/data/$PKG/cache/old-small.joybrush; restorecon /data/data/$PKG/cache/old-small.joybrush"
    bench_steps oldsmall "lineopen old-small"
fi
bench_steps big "manylayers 40 joybrush.softair oneline;saveleave;wait 90000;linecheck big;lineopen big;saveleave;wait 90000"
bench_steps many "manylayers 40 joybrush.softair lines;saveleave;wait 90000;linecheck many;lineopen many;saveleave;wait 90000"
