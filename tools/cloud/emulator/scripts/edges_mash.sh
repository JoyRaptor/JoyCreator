# Edge hunt 12-22: a toddler. 150 random taps, holds, swipes and Backs on each screen, turning the phone as it goes (same
# seed every run); fails on a crash or a freeze. Emulator only. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
crashes() { adb logcat -d -b crash | grep -c "FATAL EXCEPTION"; }
C0=0
calm() { local n; n=$(crashes); if [ "$n" -gt "$C0" ]; then say "FAIL $1: $((n - C0)) crash(es)"; adb logcat -d -b crash | tail -45 > "$OUT/crash_$(echo "$1" | tr -c 'A-Za-z0-9\n' _).txt"; else say "PASS $1: no crash"; fi; C0=$n; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
seen() { dump "${2:-}"; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }
where_is() { adb shell "find $F -name '*$1*' -type f 2>/dev/null" | tr -d '\r'; }

adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=15:duration=4" -f lavfi -i "sine=frequency=440:duration=4" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest /tmp/e.mp4
adb shell mkdir -p "$F/Clips"
adb push /tmp/e.mp4 "$F/Clips/TEST one.mp4" >/dev/null

# 5 ---------------------------------------------------------------------------
mash() { # mash <name>: random taps, holds and Backs, turning the screen now and then; the same seed every run
    adb shell "RANDOM=$2; i=0; while [ \$i -lt 150 ]; do r=\$((RANDOM % 20)); x=\$((RANDOM % 1080)); y=\$((70 + RANDOM % 1960)); if [ \$r = 0 ]; then input keyevent 4; elif [ \$r = 1 ]; then input swipe \$x \$y \$x \$y 700; elif [ \$r = 2 ]; then input swipe \$x \$y \$((RANDOM % 1080)) \$((70 + RANDOM % 1960)) 120; elif [ \$r = 3 ]; then settings put system user_rotation \$((RANDOM % 2)); else input tap \$x \$y; fi; i=\$((i + 1)); done" >/dev/null 2>&1
    adb shell settings put system user_rotation 0; settle 2; shot "mash_$1"; echo "after mash $1: $(front)"; calm "mashing the $1"
    adb shell am force-stop "$PKG"; settle 1; launch_app; settle 8
}
ADB_TIMEOUT=240
adb shell settings put system accelerometer_rotation 0
adb shell am force-stop "$PKG"; launch_app; settle 8; mash lobby 11
overlay library; mash library 22
overlay trash; mash trash 33
overlay settings; mash settings 44
overlay library; tap_text "TEST one" >/dev/null 2>&1; settle 4; mash player 55
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 5; mash space 66
adb logcat -d -b crash > "$OUT/crash-buffer.txt"
adb logcat -d | grep -E "ANR in $PKG" | head -5 | tee "$OUT/anr.txt"; [ -s "$OUT/anr.txt" ] && say "FAIL the app froze (anr.txt)"
cat "$RES"
echo "script done"
