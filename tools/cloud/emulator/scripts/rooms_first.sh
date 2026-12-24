# How long each big room's first opening takes after a quiet lobby, five cold starts each. Numbers only: run it on two builds
# and compare the middle ones. Emulator only.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"; res() { echo "$1" | tee -a "$R"; }
CLOCK="$HERE_LIB/start_clock.py"; [ -f "$CLOCK" ] || CLOCK=$(find . -name start_clock.py | head -1)
ICON="am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n $PKG/com.fadcam.SplashActivity"
through_intro; settle 5
adb shell "run-as $PKG sh -c 'echo -n > files/startclock'"
for room in studio:FaditorEditorActivity joybrush-new:JoyBrushActivity avatar:AvatarRoomActivity; do
    name=${room%%:*}; act=${room##*:}; seed=""; [ "$name" = studio ] && seed="--es seed_test 'TEST start clock'"
    for i in 1 2 3 4 5; do
        adb shell am force-stop "$PKG"; sleep 2
        adb shell "$ICON" >/dev/null 2>&1; sleep 14
        adb logcat -c; adb shell "am start -n $PKG/com.fadcam.ui.RoomDoorActivity -e room $name $seed" >/dev/null 2>&1; sleep 9
        adb logcat -d -v epoch -s StartClock:I ActivityManager:I ActivityTaskManager:I > "$OUT/$name-$i.log"
        res "INFO $name $i | $(python3 "$CLOCK" read --to "$act" "$OUT/$name-$i.log" 2>&1 | tail -1 | sed 's/^.*| //')"
    done
done
adb logcat -d -b crash | grep -q "FATAL EXCEPTION" && { res "FAIL a crash"; exit 1; }
res "PASS ran to the end"
