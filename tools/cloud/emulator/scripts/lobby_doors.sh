# The new lobby's other doors (lobby_comic opens every room and Joybot's places, lobby_capture all of Capture): every "+" corner,
# Library's "Bring in", carrying on with the last film and the last painting, and a place found by the search.
NEW_LOBBY=1
. "$HERE_LIB/lib_app.sh"
# dump: lib.sh's keeps the last list when a moving picture stops the new one, and a tap then goes where a button used to be
dump() {
    local i
    for i in 1 2 3 4; do
        adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml" >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml && return 0
        sleep 1
    done
    : > /tmp/ui.xml
}
where() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r' | grep -oE "[A-Za-z]+ t[0-9]+" | head -1; }
middle() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
home() { where | grep -q MainActivity || return 1; dump; grep -q "MusicScape: " /tmp/ui.xml && ! grep -q "overlay_fragment_container" /tmp/ui.xml; }
back_home() { for _ in 1 2 3 4 5; do home && return 0; key 4; settle 4; done; home || { echo "FAIL not back on the page: $(where)"; shot not_back; adb shell am force-stop "$PKG"; launch_app; settle 10; return 1; }; }
# came <what>: an activity of that name is in front, or the words are there and the lobby itself is not (it has most of them too)
came() { where | grep -qE "$1" && return 0; home && return 1; grep -qE "$1" /tmp/ui.xml; }
# into <name> <the panel's or corner's words> <what must come: an activity's name or words on the screen>
into() {
    local P; back_home; P=$(middle "$2"); [ -n "$P" ] || { echo "FAIL $1: nothing says \"$2\""; shot "no_$1"; return 1; }
    adb shell input tap $P
    for _ in 1 2 3 4 5 6 7 8; do settle 3; came "$3" && break; done
    shot "into_$1"
    came "$3" && echo "ok   $1 -> $(where)" || { echo "FAIL $1 did not come to $3: $(where)"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -14; return 1; }
}

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done

# a new film, and on with it
into new_film "Studio: New film" "bring in a sound" && { tap_text "Record, or bring in a sound" >/dev/null 2>&1; settle 12; where | grep -q Faditor && echo "ok   a new film opens Studio" || echo "FAIL no Studio after a new film: $(where)"; shot new_film_open; }
back_home; settle 4
into last_film "Studio: carry on with" "Faditor"

# a new painting, and on with it
into new_painting "JoyBrush: New" "JoyBrush" && { settle 14; for k in 1 2 3; do swipe $((300 + k * 120)) 700 $((380 + k * 90)) 1400 250; done; settle 3; shot painted; }
back_home; settle 4
into last_painting "JoyBrush: carry on with" "JoyBrush"

# the other corners; Sprite Lab asks the phone for a picture first
into new_character "Avatar: New" "Avatar|haracter"
into new_title "TitleScreen: New" "TextLab"
# the phone's own picker, which through_intro switched off to get past the first folder
adb shell pm enable com.android.documentsui >/dev/null 2>&1; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1
# with a picker the app first asks where the work lives: answered as a person would, on a folder made for it
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; back_home; adb shell am force-stop "$PKG"; launch_app; settle 10
if tap_text "=Make my Joy Creator folder" >/dev/null 2>&1; then
    settle 8; tap_text "=Documents" >/dev/null 2>&1 || tap_text "Documents" >/dev/null 2>&1; settle 3
    tap_text "JoyCreatorTest" >/dev/null 2>&1; settle 3
    for t in "ALLOW ACCESS TO" "Allow access to" "USE THIS FOLDER" "Use this folder"; do tap_text "$t" >/dev/null 2>&1 && break; done; settle 3
    tap_text "=ALLOW" >/dev/null 2>&1 || tap_text "=Allow" >/dev/null 2>&1; settle 6; shot folder_chosen
    tap_text "Start creating" >/dev/null 2>&1; settle 5
fi
make_test_png /tmp/joy_test_pic.png; adb push /tmp/joy_test_pic.png /sdcard/Download/joy_test_pic.png >/dev/null
into new_sprite "Sprite Lab: New" "SpriteLab|Picker|PickActivity|Chooser|Resolver"
into new_scene "MusicScape: New" "VisLab"
settle 20
into bring_in "Library: Bring in" "Picker|PickActivity|Chooser|Resolver" && {
    python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "joy_test_pic" | grep -qv '^0$' || { tap_text "Show roots" >/dev/null 2>&1; settle 2; tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3; }
    tap_text "joy_test_pic" >/dev/null 2>&1; settle 2; tap_text "=Open" >/dev/null 2>&1 || tap_text "=Select" >/dev/null 2>&1; settle 8; shot brought
    where | grep -qE "ShareIn|MainActivity" && echo "ok   a picture picked there arrives -> $(where)" || echo "FAIL the picture did not arrive: $(where)"
}

# a place found by the search
back_home; swipe 540 900 540 1700 200; settle 4; adb shell input text remote; settle 4; shot search_remote
dump; P=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "Remote camera" 0 | head -1)
[ -n "$P" ] && { adb shell input tap $P; settle 8; dump; grep -q "Search the Library for" /tmp/ui.xml && echo "FAIL the search's Remote camera opened nothing" || echo "ok   the search leads to Remote -> $(where)"; shot into_remote; } || echo "FAIL the search does not find Remote"
back_home; shot after
adb logcat -d | grep -q "dequeueBuffer failed" && echo "NOTE this phone's own graphics failed on the way: its pictures may be old ones, run it again"
adb logcat -d -s AndroidRuntime:E | head -40
