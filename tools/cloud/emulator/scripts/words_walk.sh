# Words walk: every room on a small phone (360 x 740 dp), at normal and at large text, for words that are cut off or wrap badly,
# and a list of controls with no name (no text and no spoken / hover label on them or anything inside them).
# Run with:  tools/cloud-build.ps1 emulator <ref> words_walk phone33
# Judge the pictures (w1_* normal text, w2_* large text); unnamed.txt is the label list. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
RES="$OUT/result.txt"; : > "$RES"; UN="$OUT/unnamed.txt"; : > "$UN"
say() { echo "$1" | tee -a "$RES"; }
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
for p in CAMERA RECORD_AUDIO READ_EXTERNAL_STORAGE READ_MEDIA_VIDEO READ_MEDIA_IMAGES POST_NOTIFICATIONS; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
through_intro; settle 3
choose_folder || say "INFO choose_folder stopped early"

look() {   # look <name>: picture + unnamed controls (never presses Close: it shuts TitleScreen and Joybot)
    dump   # one look, then a tap only on what is there: six blind taps a room ran the walk past its 20 minutes
    for g in "Got it" "Not now" "Skip" "Maybe later" "No thanks" "Later"; do
        [ "${1#w?_}" = whatsnew ] && break   # its own button says Got it, and shuts it
        grep -qi "text=\"$g\"" /tmp/ui.xml && { tap_text "=$g" >/dev/null 2>&1; settle 2; }
    done
    shot "$1"; dump; cp /tmp/ui.xml "$OUT/ui_$1.xml" 2>/dev/null
    python3 "$HERE_LIB/words_audit.py" /tmp/ui.xml "$1" "$PKG" | tee -a "$UN"
}
room() {   # room <picture name> <door> [extras...]
    local n="$1" d="$2"; shift 2
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -W -n "$DOOR" -e room "$d" "$@" >/dev/null 2>&1
    settle 8; look "$n"
}
adb shell wm size 720x1480; adb shell wm density 320
for pass in 1 2; do
    [ "$pass" = 1 ] && adb shell settings put system font_scale 1.0 || adb shell settings put system font_scale 1.3
    settle 3
    for r in lobby capture library settings projects supplies packs trash detect storyboard avatar joybrush-new joybot-chat whatsnew; do
        room "w${pass}_$r" "$r"
    done
    room "w${pass}_studio" studio --es seed_test "'TEST words $pass'"
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -W -n "$DOOR" -e room settings >/dev/null 2>&1; settle 8
    swipe 360 1250 360 250 500; settle 2; look "w${pass}_settings_more"
done
# Last: the emulator restarted itself twice in a row between these two (12-22), and took the other rooms' pictures with it.
for pass in 2 1; do
    [ "$pass" = 1 ] && adb shell settings put system font_scale 1.0 || adb shell settings put system font_scale 1.3
    settle 3
    for r in textlab vislab; do room "w${pass}_$r" "$r"; done
done
adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset
N=$(ls "$OUT"/*w[12]_*.png 2>/dev/null | wc -l)
[ "$N" -ge 34 ] && say "PASS $N pictures taken" || say "FAIL only $N of 36 pictures"
say "INFO $(sort -u -k2 "$UN" | wc -l) unnamed controls (unnamed.txt)"
grep -q '^FAIL' "$RES" && say "RESULT FAIL" || say "RESULT PASS"
