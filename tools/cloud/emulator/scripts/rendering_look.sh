# VOX-3f: the Rendering animation (RenderingFilmView) on the debug look screen (RenderingLookActivity).
# Shots: a burst while it moves at 200 dp and at 120 dp, then the still with the phone's animations switched off.
# rendering_look.txt holds the screen's own cost lines (frames drawn, time per frame). An emulator draws with
# software, so its times only compare one setting with another; a phone's times come from the phone queue.
ORIG_SCALE=$(adb shell settings get global animator_duration_scale 2>/dev/null | tr -d '\r')
restore_scale() { adb shell settings put global animator_duration_scale "${ORIG_SCALE:-0}"; }
trap restore_scale EXIT
ACT="$PKG/com.fadcam.debug.RenderingLookActivity"

look() {   # look <name> <dp> <fps> <burst>
    adb shell am force-stop "$PKG"
    adb logcat -c
    adb shell am start -n "$ACT" --ei dp "$2" --ei fps "$3" --ei secs 10 >/dev/null
    settle 3
    local i
    for i in $(seq 1 "$4"); do shot "$1_$i"; sleep 0.25; done
    sleep 9
    adb logcat -d -s RenderingLook | grep LOOK | sed "s/^/$1: /" | tee -a "$OUT/rendering_look.txt"
}

adb shell settings put global animator_duration_scale 1
look move200 200 20 8
look move120 120 20 3
look move200_fps60 200 60 1
look move200_fps10 200 10 1
adb shell settings put global animator_duration_scale 0
look still200 200 20 1
restore_scale

adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -30
echo "script done"
