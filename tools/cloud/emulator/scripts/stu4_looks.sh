# STU-4b / STU-4d proof on the emulator: the debug door makes TEST projects (seed_kind sprite / puppet,sound) and the UI is
# driven the way the Note 9 queue script drives it. Every step photographs and lists the screen.
#  4d: a sprite (cell 0 solid magenta) is selected, Bend turned on, then moved and scaled; after each the handles' box
#      (orange) must sit on the sprite (magenta): centre x within 25 px, bottom within 30 px.
#  4b: the Puppet drawer (chips, tool cells), the Pivot popover, the Blend popover, the Audio drawer: shots + what is listed.
. "$HERE_LIB/lib_app.sh"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
door() { adb shell "am start -W -n $DOOR $*" >/dev/null; }
say() { echo "$*" | tee -a "$OUT/result.txt"; }
look() { shot "$1"; dump "$1"; echo "--- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
box() { adb exec-out screencap > /tmp/s.raw; python3 "$HERE_LIB/rawbox.py" /tmp/s.raw "$@"; }
through_intro; settle 4
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
adb logcat -c
# ---- STU-4d: a sprite with a warp net
N4D="TEST stu4d sprite (agent) $(date +%H%M)"
door -e room studio --es seed_test "'$N4D'" --es seed_kind sprite; settle 10
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
look sprite_open 20
tap 540 878; settle 3
dump sel; grep -o 'content-desc="Bend"[^>]*' /tmp/ui.xml | head -2
bend_state() { dump >/dev/null; grep -o '<node [^>]*content-desc="Bend"[^>]*>' /tmp/ui.xml | grep -o 'checked="[a-z]*"' | head -1; }
say "INFO Bend before: $(bend_state)"
tap 987 238; settle 3
say "INFO Bend after tap: $(bend_state)"
shot bend_on
follow() { # follow <label>
    local m o
    m=$(box 255 0 255 60 574 1182); o=$(box 255 193 7 60 574 1182)
    say "INFO $1 sprite(magenta) $m  handles(orange) $o"
    if [ "$m" = none ] || [ "$o" = none ]; then say "FAIL $1: could not find both the sprite and its handles"; return; fi
    set -- "$1" $m $o
    local mc=$(( ($2 + $4) / 2 )) oc=$(( ($7 + $9) / 2 )) mb=$5 ob=$10
    local dx=$(( mc - oc )) ; [ $dx -lt 0 ] && dx=$(( -dx ))
    local dy=$(( mb - (ob - 14) )); [ $dy -lt 0 ] && dy=$(( -dy ))
    if [ $dx -le 25 ] && [ $dy -le 30 ]; then say "PASS $1: the net/handles sit on the sprite (centre off $dx px, bottom off $dy px)"
    else say "FAIL $1: the net/handles are off the sprite (centre off $dx px, bottom off $dy px)"; fi
}
follow at_start
swipe 540 878 340 1000 800; settle 3; shot moved; follow after_move
# scale: drag the bottom-right corner square outward
m=$(box 255 0 255 60 574 1182); set -- $m
swipe $4 $5 $(( $4 + 90 )) $(( $5 + 60 )) 800; settle 3; shot scaled; follow after_scale
key KEYCODE_BACK; settle 2
door -e room studio-cleanup-test --es project "'$N4D'"; settle 4
# ---- STU-4b: puppet + sound
N4B="TEST stu4b puppet (agent) $(date +%H%M)"
door -e room studio --es seed_test "'$N4B'" --es seed_kind puppet,sound; settle 10
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
hold 540 900 1100; settle 3
look pup_tab 14
tap_text "=Transform" >/dev/null 2>&1; settle 3
look transform_tab 60
tap_text "Rotation pivot" >/dev/null 2>&1; settle 3
look pivot_popover 30
key KEYCODE_BACK; settle 2
tap_text "=Blend mode" >/dev/null 2>&1; settle 3
look blend_tab 30
tap_text "▾" >/dev/null 2>&1; settle 3
look blend_popover 40
key KEYCODE_BACK; settle 2
look after_blend 12
tap_text "=Close" >/dev/null 2>&1; settle 2
tap 700 1960; settle 3
look sound_drawer 70
adb logcat -d -s StudioTestSeed PuppetFinger > "$OUT/seed.log"
door -e room studio-cleanup-test --es project "'$N4B'"; settle 4
echo done
