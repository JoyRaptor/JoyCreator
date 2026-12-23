# How much of a full phone's free space can an app use? (12-23, measuring for SpaceReserve)
jb=/sdcard/Android/data/$PKG/files/joybrush
fill=/data/local/tmp/jb_fill_TEST.bin
probe=$jb/probe_TEST.bin
trap 'adb shell rm -f $fill $probe >/dev/null 2>&1' EXIT
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 15
say() { echo "-- $1 [$(adb shell date +%T | tr -d '\r')] shell: $(adb shell df -k $jb | tail -1 | awk '{print $4}') K / app: $(adb shell run-as $PKG df -k $jb 2>&1 | tail -1 | tr -d '\r')"; }
adb shell id | tr -d '\r'; adb shell run-as $PKG id | tr -d '\r'
say start
adb shell "dd if=/dev/zero of=$probe bs=1048576 count=64 2>&1 | tail -1"
free=$(adb shell df -k /data | tr -d '\r' | tail -1 | awk '{print $4}')
ADB_TIMEOUT=300 adb shell "dd if=/dev/zero of=$fill bs=1048576 count=$((free / 1024 + 200)) 2>&1 | tail -2"
say filled-by-shell
adb shell rm -f $probe
for i in 1 2 3 4 5 6; do say "after-release-$i"; settle 5; done
echo "-- an app writing into what is left"
adb shell "run-as $PKG dd if=/dev/zero of=/data/data/$PKG/files/probe_TEST.bin bs=1048576 count=200 2>&1 | tail -3"
adb shell "run-as $PKG ls -l /data/data/$PKG/files/probe_TEST.bin"
adb shell "run-as $PKG rm -f /data/data/$PKG/files/probe_TEST.bin"
say end
echo "RESULT PASS measured"
