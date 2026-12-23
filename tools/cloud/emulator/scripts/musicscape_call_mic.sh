# MusicScape on a phone that may not listen, and with a real call coming in (12-23). Emulator only.
#   the microphone refused, twice (Android then stops asking): the demo song plays on and the room says why
#   a call rings, is answered, ends: the song waits and goes on (dumpsys audio says which players are playing)
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/lib_owed.sh"
MEDIA="$OUT/dumpsys_audio.txt"
players() { adb shell dumpsys audio | tr -d '\r' > "$MEDIA"; grep -E "AudioPlaybackConfiguration.*state:started" "$MEDIA" | grep -c "USAGE_MEDIA"; }
now() { local n; n=$(players); LAST=$n; cp "$MEDIA" "$OUT/audio_$1.txt"; echo "$1: $n playing, front $(front)" | tee -a "$OUT/players.txt"; shot "$1"; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r' | sed 's/.*\/\([^ ]*\).*/\1/'; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro
adb shell pm revoke "$PKG" android.permission.RECORD_AUDIO
adb shell am start -W -n "$PKG/com.fadcam.vislab.room.VisLabActivity" >/dev/null; settle 25
now 1_open
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); H=${W#*x}; W=${W%x*}
for i in 1 2 3; do
    adb shell input tap $((W / 2)) $((H * 86 / 1000)); settle 6       # Microphone, the middle of the three
    shot "2_asked_$i"
    if front | grep -q GrantPermissions; then
        adb shell uiautomator dump /sdcard/p.xml >/dev/null 2>&1; adb exec-out cat /sdcard/p.xml > /tmp/p.xml
        python3 "$HERE_LIB/uia.py" list /tmp/p.xml > "$OUT/asked_$i.txt"
        python3 "$HERE_LIB/uia.py" tap /tmp/p.xml "Deny" 0 | head -1 | while read -r x y; do adb shell input tap "$x" "$y"; done
        settle 2; shot "2_refused_$i"
    else echo "no question the ${i}th time"; fi
    settle 6; now "2_after_$i"
done
[ "$LAST" -ge 1 ] && pass "refused the microphone, the song plays on" || fail "refused the microphone, nothing plays"
adb emu gsm call 5551234; settle 8; now 3_ringing
[ "$LAST" = 0 ] && pass "a call rings: the song waits" || fail "a call rings and the song plays over it"
adb emu gsm accept 5551234; settle 6; now 4_talking
[ "$LAST" = 0 ] && pass "talking: still quiet" || fail "talking, and the song plays over it"
adb emu gsm cancel 5551234; settle 10; now 5_over
[ "$LAST" -ge 1 ] && pass "the call ends: it goes on" || fail "the call ended and nothing plays"
