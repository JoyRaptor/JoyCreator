# STU-4b / STU-4d proof on the emulator: the debug door makes TEST projects (seed_kind sprite / puppet,sound) and the UI is
# driven the way the Note 9 queue script drives it. Every step photographs and lists the screen.
#  4d: a sprite (cell 0 solid magenta) is selected, Bend turned on (the net), then moved and scaled; after each the handles'
#      box (orange) must stand about 27 px outside the sprite (magenta) on the left, right and bottom (14..42 px accepted).
#  4b: the Puppet drawer (chip ink contrast), the Pivot popover, the Blend popover, the Sound (Audio) drawer: shots + what is listed.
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
look sprite_open 12
tap 540 878; settle 3
bend_state() { dump >/dev/null; grep -o '<node [^>]*content-desc="Bend"[^>]*>' /tmp/ui.xml | grep -o 'checked="[a-z]*"' | head -1; }
tap 987 238; settle 3
[ "$(bend_state)" = 'checked="true"' ] && say "PASS the Bend pill turned on" || say "FAIL the Bend pill did not turn on ($(bend_state))"
shot bend_on
follow() { # follow <label>: the handles' box against the sprite
    local m o
    m=$(box 255 0 255 60 574 1182); o=$(box 255 193 7 60 574 1182)
    say "INFO $1 sprite(magenta) $m  handles(orange) $o"
    if [ "$m" = none ] || [ "$o" = none ]; then say "FAIL $1: could not find both the sprite and its handles"; return; fi
    set -- "$1" $m $o
    local ml=$(( $2 - $7 )) mr=$(( $9 - $4 )) mb=$(( ${10} - $5 ))
    if [ $ml -ge 14 ] && [ $ml -le 42 ] && [ $mr -ge 14 ] && [ $mr -le 42 ] && [ $mb -ge 14 ] && [ $mb -le 42 ]; then
        say "PASS $1: the handles and net sit on the sprite (gaps left $ml, right $mr, bottom $mb px)"
    else say "FAIL $1: the handles are off the sprite (gaps left $ml, right $mr, bottom $mb px; want 14..42)"; fi
    FOLLOW_M="$m"; FOLLOW_O="$o"
}
follow at_start
# drag the sprite by a spot between the net dots (a dot would bend it instead)
swipe 505 915 355 1015 900; settle 3; shot moved; follow after_move
m0=($FOLLOW_M); [ "${m0[0]}" -lt 420 ] && say "PASS the sprite moved left (now at x ${m0[0]})" || say "FAIL the drag did not move the sprite (x ${m0[0]})"
# scale: drag the handles' bottom-right corner square outward
set -- $FOLLOW_O
swipe $(( $3 - 13 )) $(( $4 - 13 )) $(( $3 + 70 )) $(( $4 + 40 )) 900; settle 3; shot scaled; follow after_scale
set -- $FOLLOW_M; w1=$(( $3 - $1 ))
[ $w1 -gt 215 ] && say "PASS the sprite grew (width $w1 px, was about 190)" || say "FAIL the corner drag did not grow the sprite (width $w1 px)"
key KEYCODE_BACK; settle 2
door -e room studio-cleanup-test --es project "'$N4D'"; settle 4
# ---- STU-4b: puppet + sound
N4B="TEST stu4b puppet (agent) $(date +%H%M)"
door -e room studio --es seed_test "'$N4B'" --es seed_kind puppet,sound; settle 10
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
hold 540 900 1100; settle 3
look pup_tab 14
if has "=Grab" && has "=Hip" && has "=Chest"; then say "PASS the Puppet tab shows its chips (Hip, Chest) and tool cells (Grab)"; else say "FAIL the Puppet tab is not showing"; fi
hb=$(python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "=Hip" | head -1); say "INFO Hip chip node: $hb"
b=$(grep -o 'text="Hip"[^>]*bounds="\[[0-9,]*\]\[[0-9,]*\]"' /tmp/ui.xml | head -1 | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | tr -d '[]' | tr ',' ' ' | tr '\n' ' ')
if [ -n "$b" ]; then
    set -- $b
    cr=$(box contrast $(( $1 - 18 )) $(( $2 - 8 )) $(( $3 + 18 )) $(( $4 + 8 )))
    say "INFO Hip chip ink contrast: $cr (ratio fill ink)"
    set -- $cr
    awk -v r="$1" 'BEGIN{exit !(r>=3.0)}' && say "PASS the selected puppet chip's ink reads on its fill (contrast $1:1)" || say "FAIL the selected puppet chip's ink is hard to read (contrast $1:1, want 3 or more)"
fi
tap_text "=Transform" >/dev/null 2>&1; settle 3
look transform_tab 12
tap_text "Rotation pivot" >/dev/null 2>&1; settle 3
look pivot_popover 14
dump; [ "$(python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Rotation pivot")" -ge 2 ] && say "PASS the pivot popover opened (its title shows)" || say "FAIL the pivot popover did not open"
key KEYCODE_BACK; settle 2
tap_text "=Blend mode" >/dev/null 2>&1; settle 3
look blend_tab 12
tap_text "▾" >/dev/null 2>&1; settle 3
look blend_popover 14
has "Multiply" && say "PASS the blend popover opened (modes listed)" || say "FAIL the blend popover did not open"
key KEYCODE_BACK; settle 2
tap_text "=Close" >/dev/null 2>&1; settle 2
hold 700 1990 1100; settle 3
look sound_drawer 40
shot sound_drawer_again
if has "=Sound"; then say "PASS the Sound (Audio) drawer opened"; else say "LOOK no 'Sound' tab found after holding the sound clip (see sound_drawer)"; fi
adb logcat -d -s StudioTestSeed PuppetFinger > "$OUT/seed.log"
door -e room studio-cleanup-test --es project "'$N4B'"; settle 4
echo done
