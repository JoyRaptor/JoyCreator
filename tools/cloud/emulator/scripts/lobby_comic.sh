# The lobby as one page of panels (owner, 2027-01-01). Day one, every panel in and back, a corner in and back, a painting
# made and seen on the page, Joybot's five small places, the hidden depth bench, sideways, the biggest text, a small
# phone. Two films of the flying. WHAT=quick leaves out the rooms one by one.
. "$HERE_LIB/lib_app.sh"
ORIG_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
trap 'adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"; adb shell settings put system user_rotation "${ORIG_ROT:-0}"; adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset' EXIT
where() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r' | grep -oE "[A-Za-z]+ t[0-9]+" | head -1; }
# middle <label>: "x y" of the view with this label
middle() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
# on the page itself: the main screen, its panels there, nothing open over it
home() { where | grep -q MainActivity || return 1; dump; grep -q "MusicScape: " /tmp/ui.xml && ! grep -q "overlay_fragment_container" /tmp/ui.xml; }
back_home() { for _ in 1 2 3 4; do home && return 0; key 4; settle 3; done; home || { echo "FAIL not back on the page: $(where)"; shot not_back; launch_app; settle 5; return 1; }; }
# The runner switches movement off (steady taps); a film needs it, and eight times as long, or this slow screen shows three pictures of it.
film() { adb shell settings put global animator_duration_scale 8; settle 1; adb shell screenrecord --size 540x1110 --bit-rate 8000000 --time-limit "$2" "/sdcard/$1.mp4" & FILM=$!; sleep 1.2; }
film_end() { wait "$FILM"; adb pull "/sdcard/$1.mp4" "$OUT/$1.mp4" >/dev/null 2>&1; adb shell rm -f "/sdcard/$1.mp4"; adb shell settings put global animator_duration_scale 0; }
OUT="${OUT:-$PWD/emu-out}"

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot day_one

# each room, in and out
for room in "Studio: Cut" "Capture: Film" "JoyBrush: Paint" "Avatar: Bring" "TitleScreen: Film" "Sprite Lab: Make" "MusicScape: See" "Library: All"; do
    P=$(middle "$room"); [ -n "$P" ] || { echo "FAIL no panel $room"; continue; }
    adb shell input tap $P; settle 8
    home && echo "FAIL $room opened nothing" || echo "ok   $room -> $(where)"
    shot "in_$(echo "$room" | cut -d: -f1 | tr -d ' ')"; back_home
done
shot after_rooms

# Portal: no such room in this version, and then with a computer it once knew
P=$(middle "Portal: "); [ -n "$P" ] && { adb shell input tap $P; sleep 1; shot portal_not_here; settle 3; back_home; }
make_test_png /tmp/wall.png
adb push /tmp/wall.png /data/local/tmp/wall.png >/dev/null; adb shell chmod 644 /data/local/tmp/wall.png
adb shell "run-as $PKG sh -c 'mkdir -p no_backup/lobby_portal; cat /data/local/tmp/wall.png > no_backup/lobby_portal/wall.jpg; printf \"Claude test PC\" > no_backup/lobby_portal/name; ls -l no_backup/lobby_portal'"

# a painting, made from the corner; the page flies, filmed in and out
P=$(middle "JoyBrush: New"); film fly_new 7
adb shell input tap $P; film_end fly_new; settle 2
for k in 1 2 3 4 5; do swipe $((250 + k * 90)) 700 $((350 + k * 80)) 1500 250; done
shot painted; where
back_home; settle 2; shot with_a_painting
P=$(middle "Avatar: "); film fly_in 14
adb shell input swipe $P $P 350; sleep 5; key 4
film_end fly_in
settle 2; back_home

# Joybot and his five places
tap_text "=Joybot"; settle 5; shot joybot
for w in Setup Bits Remote Detect Packs; do
    tap_text "=$w" >/dev/null 2>&1 || { echo "FAIL Joybot has no $w"; continue; }
    settle 4; echo "ok   Joybot $w -> $(where)"; shot "joybot_$w"; back_home; tap_text "=Joybot"; settle 4
done
key 4; settle 2; back_home

# the picture behind the windows, tilted both ways (movement on, or the page does not listen to the tilt)
adb shell settings put global animator_duration_scale 1; key 3; settle 2; launch_app; settle 4
adb emu sensor set acceleration 0:0:9.8; settle 1; shot tilt_flat
adb emu sensor set acceleration 3.5:0:9.1; sleep 0.7; shot tilt_one_side
adb emu sensor set acceleration -3.5:0:9.1; sleep 0.7; shot tilt_other_side
adb emu sensor set acceleration 0:0:9.8

# two fingers held: the bench for the depths, and a slider pulled
two_fingers() {
    local dev x y mx my
    dev=$(adb shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/{d=$NF} /ABS_MT_POSITION_X/{print d; exit}')
    mx=$(adb shell getevent -pl "$dev" | tr -d '\r' | grep ABS_MT_POSITION_X | grep -oE "max [0-9]+" | cut -d' ' -f2)
    my=$(adb shell getevent -pl "$dev" | tr -d '\r' | grep ABS_MT_POSITION_Y | grep -oE "max [0-9]+" | cut -d' ' -f2)
    echo "two fingers on $dev ($mx x $my)"
    x=$((mx / 3)); y=$((my / 3))
    adb shell "S='sendevent $dev'; \$S 3 47 0; \$S 3 57 100; \$S 3 53 $x; \$S 3 54 $y; \$S 1 330 1; \$S 0 0 0; \$S 3 47 1; \$S 3 57 101; \$S 3 53 $((x * 2)); \$S 3 54 $y; \$S 0 0 0; sleep 1.5; \$S 3 47 0; \$S 3 57 4294967295; \$S 3 47 1; \$S 3 57 4294967295; \$S 1 330 0; \$S 0 0 0"
}
two_fingers; settle 2; shot bench; dump bench
if grep -q "lobby_comic_tuner" /tmp/ui.xml; then
    P=$(middle "Pictures"); set -- $P; swipe "$1" "$2" 900 "$2" 400; settle 1; shot bench_pulled
    tap_text "=Flip X"; tap_text "=Copy"; settle 1; shot bench_flipped; tap_text "=Reset"; settle 1; tap_text "=Done"; settle 1
else echo "FAIL no bench"; fi
adb shell settings put global animator_duration_scale 0; launch_app; settle 3; back_home

# the swipe down is still the search; the sizes
swipe 540 900 540 1700 200; settle 3; shot search; key 4; settle 1; key 4; settle 2; back_home
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; settle 6; shot sideways
adb shell settings put system user_rotation 0; settle 5
adb shell settings put system font_scale 1.5; settle 6; shot big_text
adb shell settings put system font_scale 1.0; settle 4
adb shell wm size 720x1280; adb shell wm density 320; settle 7; shot small_phone
adb shell wm size 1768x2208; adb shell wm density 420; settle 7; shot fold_open
adb shell wm size 904x2316; adb shell wm density 420; settle 7; shot fold_cover
adb shell wm size reset; adb shell wm density reset; settle 5
adb logcat -d -s AndroidRuntime:E | head -60
