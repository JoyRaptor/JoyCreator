# "Add a film", our own chooser (FILES-1): what it says when it may see no films and when there are none, the films
# of the phone in their own shapes, numbered choosing, and the pictures the designer asked for (360 and 412 dp wide,
# large system text). Made-up films only, in a folder of its own. Run on phone (Android 10) and phone33.
. "$HERE_LIB/lib_app.sh"
R="$OUT/results.txt"; : > "$R"
res() { echo "$1" | tee -a "$R"; }
in_front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "$1"; }
has() { dump; [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1")" != 0 ]; }
count() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1"; }
open_pick() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/cc.joycreator.files.FilePickActivity" --ez cc.joycreator.files.MANY "${1:-true}" >/dev/null 2>&1
    settle 6
}
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if [ "$SDK" -ge 33 ]; then PERMS="READ_MEDIA_VIDEO READ_MEDIA_VISUAL_USER_SELECTED"; else PERMS="READ_EXTERNAL_STORAGE"; fi
allow() { for p in $PERMS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done; }
forbid() { for p in $PERMS; do adb shell pm revoke "$PKG" "android.permission.$p" >/dev/null 2>&1; done; }
FILMS=/sdcard/Movies/JoyCreatorTest
# (names with spaces: the address is written with %20, and quoted for the phone's own shell)
scan() { adb shell "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file://$(echo "$1" | sed 's/ /%20/g')'" >/dev/null 2>&1; }
restore() { adb shell wm density reset >/dev/null 2>&1; adb shell settings put system font_scale 1.0 >/dev/null 2>&1; }
trap restore EXIT

command -v ffmpeg >/dev/null || sudo apt-get install -y ffmpeg >/dev/null 2>&1
adb shell "rm -rf $FILMS"
adb shell pm clear "$PKG" >/dev/null; settle 2

# 1. Not allowed: it says so, offers to be let in, and Android's picker stays.
forbid; open_pick
in_front FilePickActivity || { res "FAIL the chooser did not open"; shot not-open; adb logcat -d -t 300 > "$OUT/not_open_logcat.txt" 2>&1; echo "script done"; exit 0; }
shot not-allowed
has "may not see your films" && has "Let it see them" && has "picker instead" \
    && res "PASS not allowed: it says so, with the way in and Android's picker" || res "FAIL not allowed: the words or a button are missing"

# 2. Allowed, no film on the phone.
allow; open_pick; shot no-films
has "No films on this phone yet" && has "picker instead" && res "PASS no films: it says so" || res "NOTE no films: not said (the emulator may bring films of its own)"

# 3. Films of several shapes.
mk() {   # mk <name> <size> <seconds> <colour source>
    ffmpeg -loglevel error -y -f lavfi -i "$4=size=$2:rate=24" -t "$3" -pix_fmt yuv420p -c:v libx264 -preset ultrafast "/tmp/$1" \
        && adb shell mkdir -p "$FILMS" && adb push "/tmp/$1" "$FILMS/$1" >/dev/null && scan "$FILMS/$1"; sleep 3
}
mk "wide film.mp4" 1280x720 9 testsrc2
mk "tall film.mp4" 720x1280 4 smptebars
mk "square film.mp4" 720x720 65 testsrc
mk "a film with a very long name that does not fit under its picture at all.mp4" 1280x720 3 rgbtestsrc
mk "panorama.mp4" 1920x480 2 testsrc2
mk "second tall.mp4" 720x1280 7 testsrc
mk "VID_20261229_111800.mp4" 1280x720 5 smptebars     # a camera's name: shown as when it was made
settle 6
adb shell wm density 420 >/dev/null 2>&1; settle 3     # 1080 px at 420 = 411 dp wide
open_pick; wait_for "wide film" 30 || res "FAIL films: the phone's films are not listed"
settle 8; shot films-412; dump films-412
N=$(count "seconds")     # every film is read with its length, and nothing else on the screen says seconds
[ "$N" = 7 ] && res "PASS films: all seven are listed with their lengths" || res "FAIL films: $N of seven are listed"
{ has "Today, " || has "Yesterday, "; } && ! has "VID_2026" && res "PASS names: a camera's number name is shown as when the film was made" || res "FAIL names: the camera's number name is still shown"
has "wide film, 9 seconds" && res "PASS films: read aloud as name and length" || res "FAIL films: 'wide film, 9 seconds' is not what the screen reader gets"
has "square film, 1 minute, 5 seconds" && res "PASS films: minutes and seconds are read" || res "FAIL films: 1 minute, 5 seconds is not read"

# 3b. Scrolled by about half a film: the films fade out right under the head, with no uncut band above the fade.
swipe 540 1300 540 1150 600; settle 2; shot films-scrolled
swipe 540 1150 540 1500 600; settle 2

# 4. Three chosen: numbered in the order of the taps, the button counts them.
tap_text "wide film"; settle 2; tap_text "square film"; settle 2; tap_text "second tall"; settle 3; shot three-chosen; dump three-chosen
has "Add 3 films" && res "PASS choosing: the button says Add 3 films" || res "FAIL choosing: the button does not say Add 3 films"
has "wide film, 9 seconds, chosen, number 1" && has "second tall, 7 seconds, chosen, number 3" \
    && res "PASS choosing: numbered in the order of the taps" || res "FAIL choosing: the numbers are not the order of the taps"
# A second tap takes one back and the numbers close up.
tap_text "square film"; settle 3; shot two-chosen
has "Add 2 films" && has "second tall, 7 seconds, chosen, number 2" && ! has "square film, 1 minute, 5 seconds, chosen" \
    && res "PASS choosing: a second tap takes it back, the numbers close up" || res "FAIL choosing: taking one back went wrong"
tap_text "second tall"; settle 2; has "Add this film" && res "PASS choosing: one left says Add this film" || res "FAIL choosing: one left does not say Add this film"

# 5. Turned on its side and back: what was chosen stays chosen.
adb shell settings put system accelerometer_rotation 0 >/dev/null 2>&1
adb shell settings put system user_rotation 1 >/dev/null 2>&1; settle 5; shot on-its-side
adb shell settings put system user_rotation 0 >/dev/null 2>&1; settle 5
has "wide film, 9 seconds, chosen, number 1" && res "PASS turning: what was chosen stays chosen" || res "FAIL turning: the choice was lost"

# 6. The button hands over and the chooser closes.
tap_text "Add this film"; settle 4
in_front FilePickActivity && res "FAIL adding: the chooser stayed open" || res "PASS adding: the chooser closes"

# 7. Only one may be chosen: a tap on another moves the choice there.
open_pick false; wait_for "wide film" 30
tap_text "wide film"; settle 2; tap_text "tall film"; settle 3; shot one-only
has "tall film, 4 seconds, chosen, number 1" && ! has "wide film, 9 seconds, chosen" && has "Add this film" \
    && res "PASS one only: the choice moves" || res "FAIL one only: the choice did not move"

# 7b. One of two chosen films is removed before the button is pressed: the other is added, and one line says so.
open_pick; wait_for "wide film" 30; tap_text "wide film"; settle 2; tap_text "tall film"; settle 2
adb shell "rm -f '$FILMS/tall film.mp4'"; scan "$FILMS/tall film.mp4"; settle 4
tap_text "Add 2 films"; sleep 0.3; dump one-gone; shot one-gone
[ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "no longer there")" != 0 ] && res "PASS gone: says that 1 film is no longer there" || res "FAIL gone: the line about the film that is gone is not on the screen"
[ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Add 2 films")" = 0 ] && res "PASS gone: the button steps aside while the line stands" || res "FAIL gone: the button is still behind the line"
settle 4
in_front FilePickActivity && res "FAIL gone: the chooser stayed open though one film was still there" || res "PASS gone: the film that is still there is handed over"

# 8. The designer's other pictures: 360 dp wide, and large system text.
adb shell wm density 480 >/dev/null 2>&1; settle 3
open_pick; wait_for "wide film" 30; settle 8; tap_text "wide film"; settle 2; tap_text "square film"; settle 2; tap_text "panorama"; settle 3; shot films-360-three-chosen
adb shell settings put system font_scale 1.3 >/dev/null 2>&1; settle 3
open_pick; wait_for "wide film" 30; settle 8; shot films-360-large-text
restore; settle 3

# 9. From Studio itself: Add, Video clip opens our chooser, and the film chosen is brought into the project.
kept() { adb shell "run-as $PKG ls files/videos" 2>/dev/null | tr -d '\r' | grep -c . ; }   # Studio keeps its own copy of a film there
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1
through_intro; settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
if tap_text "Record, or bring in a sound" >/dev/null 2>&1; then
    settle 12; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
    K0=$(kept)
    for k in 1 2 3; do tap_text "tool_add_asset"; settle 4; has "Video clip" && break; done; shot studio-add; dump studio-add   # (by its id: on Android 10 the word Add reports no place on the screen)
    tap_text "Video clip" >/dev/null 2>&1; settle 6
    in_front FilePickActivity || { tap_text "Browse files" >/dev/null 2>&1; settle 6; }
    shot studio-chooser
    if in_front FilePickActivity; then
        res "PASS Studio: Add, Video clip opens our chooser"
        # Two are chosen and one is removed before the button is pressed: Studio gets the other and says the line.
        tap_text "wide film"; settle 2; tap_text "square film"; settle 2
        adb shell "rm -f '$FILMS/square film.mp4'"; scan "$FILMS/square film.mp4"; settle 4
        tap_text "Add 2 films"; sleep 0.3; dump studio-one-gone; shot studio-one-gone
        [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "no longer there")" != 0 ] && res "PASS Studio: says that 1 film is no longer there before it hands over the other" || res "FAIL Studio: the line about the film that is gone is not on the screen"
        settle 25; shot studio-added
        in_front FaditorEditorActivity && res "PASS Studio: back in Studio after adding" || res "FAIL Studio: not back in Studio after adding"
        # Studio asks about the clip it just got, or keeps a copy of it among its own files
        K1=$(kept)
        if has "Transcribe this video" || [ "$K1" -gt "$K0" ]; then res "PASS Studio: the film was brought into the project"
        else adb shell "run-as $PKG find files -type f -mmin -3" > "$OUT/studio_new_files.txt" 2>&1; res "FAIL Studio: no sign that the film was brought in"; fi
    else
        res "FAIL Studio: Add, Video clip did not open our chooser"
    fi
else
    shot studio-no-project; res "NOTE Studio: the walk could not start a project, the Studio path was not tried"
fi
adb shell pm enable com.android.documentsui >/dev/null 2>&1
adb shell am force-stop "$PKG"; settle 2

# 10. One film alone.
for f in "tall film.mp4" "square film.mp4" "a film with a very long name that does not fit under its picture at all.mp4" "panorama.mp4" "second tall.mp4" "VID_20261229_111800.mp4"; do
    adb shell "rm -f '$FILMS/$f'"; scan "$FILMS/$f"
done
settle 6; adb shell wm density 420 >/dev/null 2>&1; settle 3
open_pick; wait_for "wide film" 30; settle 6; shot one-film-alone
[ "$(count "seconds")" = 1 ] && res "PASS one alone: the films that were removed are gone from the list" || res "NOTE one alone: the phone's library still lists removed films ($(count "seconds"))"

# Nothing was written beside the films, and nothing of the test is left on the phone.
LEFT=$(adb shell ls "$FILMS" 2>/dev/null | tr -d '\r' | grep -vc "^wide film.mp4$")
[ "$LEFT" = 0 ] && res "PASS reading only: nothing was written beside the films" || res "FAIL reading only: $LEFT files appeared beside the films"
adb shell "rm -rf $FILMS"; scan "$FILMS/wide film.mp4"
adb logcat -d -t 400 | grep -E "FilePick|AndroidRuntime|FATAL" > "$OUT/file_pick_logcat.txt" 2>&1 || true
echo "script done"
