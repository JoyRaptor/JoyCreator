# Owner 12-11, VisLab half: the editor drawer's head on a wide window must show ONE place button (not the beside and
# tall-column pair), labelled with where the drawer is and what a tap does; three taps visit three places and come
# back. Half pixels, look held still (as vislab_wide); places from the debug probe's view list. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

turn() { adb shell settings put system user_rotation "$1"; settle 8; }
probe() { adb shell am broadcast -n "$PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe" "$@" >/dev/null; settle 3; }
# (adb shell runs the line through the device's shell: labels with spaces go in single quotes inside)
press() { probe --es do press --es label "'$1'"; adb logcat -d -s JoybotProbe:I | grep "PROBE press" | tail -1 | sed 's/.*PROBE /== /'; settle "${2:-3}"; }
state() { probe --es do state; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | sed "s/.*PROBE /== $1: /"; }
shape() { probe --es do state >/dev/null; adb logcat -d -s JoybotProbe:I | grep "PROBE state" | tail -1 | python3 -c "
import re, sys
m = re.search(r'window=(\d+)x(\d+)', sys.stdin.read())
print('unknown' if not m else ('wide' if int(m.group(1)) > int(m.group(2)) else 'tall'))"; }
go() { turn 0; [ "$(shape)" = "$1" ] || turn 1; echo "shape now: $(shape)"; }
# look <name>: a picture, and where everything in the room is
look() {
    shot "$1"
    echo "-- views $1"
    adb logcat -c
    probe --es do views
    adb logcat -d -s JoybotProbe:I | grep "PROBE view" | sed 's/.*PROBE view /   /'
}


through_intro
settle 3
read -r W H < <(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //; s/x/ /')
D=$(adb shell wm density | tail -1 | tr -d '\r' | sed 's/.*: //')
adb shell wm size "$((W / 2))x$((H / 2))"
adb shell wm density "$((D / 2))"
ORIG_ROT=$(adb shell settings get system user_rotation | tr -d '\r')
trap 'adb shell settings put system user_rotation "${ORIG_ROT:-0}"; adb shell wm size reset; adb shell wm density reset' EXIT
adb shell settings put system accelerometer_rotation 0
turn 0
probe --es do watch
adb shell am start -n "$PKG/com.fadcam.vislab.room.VisLabActivity" --ez vislab_still true
settle 20
go wide
settle 4
press "Open the editor" 5
# placebuttons <label>: the drawer head's place buttons from the probe's view list
placebuttons() {
    adb logcat -c; probe --es do views
    adb logcat -d -s JoybotProbe:I | grep "PROBE view" | grep -E "'(Drawer |Tall column)" | sed 's/.*PROBE view /   /' > /tmp/pb.txt
    shot "$1"
}
placebuttons wide_editor
cat /tmp/pb.txt | sed 's/^/INFO place button:/'
n=$(grep -c . /tmp/pb.txt)
if [ "$n" = 1 ] && grep -q ': tap' /tmp/pb.txt; then echo "VERDICT PASS vislab one: one place button, its label says where and what a tap does"
else echo "VERDICT FAIL vislab one: $n place buttons (want one that says where the drawer is and what a tap does)"; fi
first=$(grep -o "'[^']*'" /tmp/pb.txt | head -1 | tr -d "'")
seen="$first"
for k in 1 2 3; do
    short=$(grep -o "'[^']*'" /tmp/pb.txt | head -1 | tr -d "'")
    [ -n "$short" ] || break
    # the probe's view list cuts labels at 40 characters and press wants the whole label: the three known ones
    lab=""
    for full in "Drawer along the bottom: tap to put it beside the picture" "Drawer beside the picture: tap for a tall column" "Drawer in a tall column: tap to put it along the bottom"; do
        case "$full" in "$short"*) lab="$full";; esac
    done
    [ -n "$lab" ] || { echo "INFO no full label for '$short'"; break; }
    press "$lab" 4
    placebuttons "wide_tap$k"
    now=$(grep -o "'[^']*'" /tmp/pb.txt | head -1 | tr -d "'")
    echo "INFO after tap $k: $now"
    seen="$seen
$now"
done
if [ "$n" = 1 ]; then
    u=$(echo "$seen" | head -3 | sort -u | grep -c .)
    if [ "$u" = 3 ] && [ "$(echo "$seen" | tail -1)" = "$first" ]; then echo "VERDICT PASS vislab cycle: three taps visit three places and come back"
    else echo "VERDICT FAIL vislab cycle: $(echo "$seen" | tr '\n' ';')"; fi
fi
echo "script done"
