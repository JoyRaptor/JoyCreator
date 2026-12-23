# MusicScape on a phone that may not listen, and with a real call coming in (12-23). Emulator only.
#   the microphone refused, twice (Android then stops asking): the demo song plays on and the room says why
#   a call rings, is answered, ends: the song waits and goes on (dumpsys audio says which players are playing)
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/lib_owed.sh"
players() { adb shell dumpsys audio | tr -d '\r' | grep -E "AudioPlaybackConfiguration" | grep -E "USAGE_MEDIA" | grep -c "state:started"; }
now() { echo "$1: $(players) playing" | tee -a "$OUT/players.txt"; shot "$1"; }
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro
adb shell pm revoke "$PKG" android.permission.RECORD_AUDIO
adb shell pm clear-permission-flags "$PKG" android.permission.RECORD_AUDIO user-set user-fixed
adb shell am start -W -n "$PKG/com.fadcam.vislab.room.VisLabActivity" >/dev/null; settle 12
now 1_open
for i in 1 2 3; do
    tap_text "Listen to the room through the microphone" || tap_text "Microphone"; settle 4
    shot "2_asked_$i"
    adb shell uiautomator dump /sdcard/p.xml >/dev/null 2>&1; adb exec-out cat /sdcard/p.xml > /tmp/p.xml
    python3 "$HERE_LIB/uia.py" tap /tmp/p.xml "Don" 0 | head -1 | while read -r x y; do adb shell input tap "$x" "$y"; done
    settle 1; shot "2_refused_$i"; settle 4
    now "2_after_$i"
done
[ "$(players)" -ge 1 ] && pass "refused the microphone, the song plays on" || fail "refused the microphone, nothing plays"
adb emu gsm call 5551234; settle 7; now 3_ringing
[ "$(players)" = 0 ] && pass "a call rings: the song waits" || fail "a call rings and the song plays over it"
adb emu gsm accept 5551234; settle 5; now 4_talking
[ "$(players)" = 0 ] && pass "talking: still quiet" || fail "talking, and the song plays over it"
adb emu gsm cancel 5551234; settle 8; now 5_over
[ "$(players)" -ge 1 ] && pass "the call ends: it goes on" || fail "the call ended and nothing plays"
