# The loupe over a painted computer screen, no computer (debug LoupeLookActivity): resting, pointing, and taking a window by its
# bar, edge and corner. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

size() { adb shell wm size $(($1 * 2))x$(($2 * 2)); adb shell wm density 320; settle 3; }
open() {
    adb shell am force-stop "$PKG"; adb logcat -c
    adb shell am start -W -n "$PKG/cc.joycreator.portal.LoupeLookActivity" >/dev/null; settle 3
    AT=($(adb logcat -d -s LoupeLook:I | grep -o 'at \[.*' | tail -1 | tr -d 'at[]' | tr ',' ' ')); echo "places ${AT[*]}"
}
# drag NAME PLACE DX DY: finger down there, away in steps, a picture while it is still down, then up
drag() {
    local x=${AT[$(($2 * 2))]} y=${AT[$(($2 * 2 + 1))]} s="input motionevent DOWN" i
    s="$s $x $y"
    [ -n "$5" ] || s="$s; sleep 0.3"                # an edge wants a finger that rests; "quick" does not
    for i in 1 2 3 4 5; do s="$s; input motionevent MOVE $((x + $3 * i / 5)) $((y + $4 * i / 5))"; done
    adb shell "$s"; settle 1; shot "$1"; adb shell input motionevent UP $((x + $3)) $((y + $4)); settle 1
}
through_intro
size 360 740; open; shot "screen"
adb shell input motionevent DOWN ${AT[0]} ${AT[1]}; settle 0.4; shot "rest_on_bar"; adb shell input motionevent UP ${AT[0]} ${AT[1]}
drag "bar_taken" 0 -60 40 quick
open; drag "edge_passed_by" 1 60 6 quick
open; drag "edge_taken" 1 60 6
open; drag "corner_taken" 2 50 40
open; drag "over_text" 3 -80 10
open; drag "at_the_foot" 4 40 6
size 740 360; open; drag "side_bar_taken" 0 -200 30
drag "side_goes_to_the_other_corner" 3 480 -260
open; drag "side_corner_taken" 2 80 40
settle 1; shot "loupe_gone"
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s LoupeLook:V AndroidRuntime:E | tail -n 40
