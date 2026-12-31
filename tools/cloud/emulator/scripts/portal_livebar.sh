# The live screen's top bar, no computer (debug LiveBarLookActivity): the names under the name, the ear and its volume.
# Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

size() { adb shell wm size $(($1 * 2))x$(($2 * 2)); adb shell wm density 320; settle 3; }
open() {
    adb shell am force-stop "$PKG"
    adb shell am start -W -n "$PKG/cc.joycreator.portal.LiveBarLookActivity" "$@" >/dev/null; settle 3; dump
}
at() { python3 - "$1" <<'PY'
import sys, xml.etree.ElementTree as ET, re
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if (n.get("content-desc") or n.get("text") or "").startswith(sys.argv[1]):
        x = list(map(int, re.findall(r"\d+", n.get("bounds"))))
        print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2)
        break
PY
}
loud() { adb shell dumpsys audio | sed -n '/STREAM_MUSIC/,/Devices/p' | tr -d '\n' | cut -c1-240; echo; }
through_intro
adb logcat -c
# A finger on the ear: held for a picture, taken to places (dp from where it went down, across and down), let go.
held() { adb shell input motionevent DOWN $X $Y; settle .6; shot "$1"; }
to() { adb shell "input motionevent MOVE $((X + $2 / 2)) $((Y + $3 / 2)); input motionevent MOVE $((X + $2 * 2)) $((Y + $3 * 2))"; settle .4; shot "$1"; LX=$((X + $2 * 2)); LY=$((Y + $3 * 2)); }
up() { adb shell input motionevent UP $LX $LY; loud; }
ear() { L=$1; shift; open -e loud $L "$@"; set -- $(at "Its sound"); X=$1; Y=$2; LX=$X; LY=$Y; echo "ear at $X $Y"; }
said() { dump; echo "$1: $(grep -o 'content-desc="[^"]*sound[^"]*"' /tmp/ui.xml)"; loud; }
slides() {
    N=$((X0 / 2 - 6)); [ $N -gt 205 ] && N=205
    ear 1; held "$1_quiet_touched"; to "$1_quiet_louder" 40 0; to "$1_quiet_full" 205 0; up
    ear 7; held "$1_middle_touched"; to "$1_middle_louder" 25 0; to "$1_middle_silent" -$N 0; up
    ear 15; held "$1_loud_touched"; to "$1_loud_quieter" -30 0; to "$1_loud_silent" -$N 0; up; said "$1 slid to silent"
}
size 360 740; open; X0=288; slides up
ear 0; adb shell input tap $X $Y; settle .3; shot "up_tapped_at_silent"; said "tapped at silent"
ear 7; adb shell input motionevent DOWN $X $Y; to "up_begun_upward" 0 -36; to "up_begun_upward_most" 0 -46; up
ear 7; adb shell input motionevent DOWN $X $Y; to "up_begun_downward" 0 35; to "up_begun_downward_silent" 0 120; up
ear 7; adb shell "input motionevent DOWN $X $Y; input motionevent MOVE $((X + 4)) $((Y + 24)); input motionevent MOVE $((X + 60)) $((Y + 30)); input motionevent MOVE $((X + 90)) $((Y + 30))"; settle .4; shot "up_rolled_then_across"
LX=$((X + 90)); LY=$((Y + 30)); up
ear 7; to_() { adb shell "input motionevent DOWN $X $Y; input motionevent MOVE $((X + 40)) $Y; input motionevent MOVE $((X + 60)) $Y; input motionevent UP $((X + 60)) $Y"; }
to_; shot "up_let_go"
ear 7; to_; adb shell "input motionevent DOWN $((X + 60)) $Y; input motionevent MOVE $((X + 80)) $Y; input motionevent MOVE $((X + 100)) $Y"; settle .4; shot "up_taken_again"; LX=$((X + 100)); LY=$Y; up; settle 2; shot "up_light_gone"
ear 7; held "up_looked"; up; settle 1; said "only looked"
ear 7; adb shell input tap $X $Y; settle 1; said "tapped"; shot "up_tapped"
for l in 1 7 15; do ear $l -e hand left; held "up_left_hand_$l"; up; done
open; set -- $(at "Studio. Go"); adb shell input tap $1 $2; settle 1; shot "up_names"
open; adb shell "input keyevent KEYCODE_VOLUME_UP; input keyevent KEYCODE_VOLUME_UP"; shot "up_buttons"
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do adb shell input keyevent KEYCODE_VOLUME_DOWN; done; shot "up_buttons_silent"
settle 3; shot "up_buttons_gone"
open -e hint yes -e loud 7; shot "up_hint"
size 740 360; X0=1048; slides side
open; adb shell input keyevent KEYCODE_VOLUME_UP; settle .4; shot "side_buttons"
open -e hint yes -e loud 7; shot "side_hint"
adb shell settings put system font_scale 1.5; size 320 600; X0=208; slides small
open; adb shell input keyevent KEYCODE_VOLUME_UP; settle .4; shot "small_buttons"
open -e hint yes -e loud 7; shot "small_hint"
adb shell settings put system font_scale 1.0
# The real page, the engine a stub: its bar along the top, and its lists down from there.
real() { adb shell am force-stop "$PKG"; adb shell am start -W -n "$PKG/cc.joycreator.portal.PortalScreenActivity" --es to pc --es name "'Studio laptop'" >/dev/null; sleep 1.5; }
size 360 740; real; shot "real_up"
adb shell input tap 360 180; sleep 1; dump; set -- $(at "More"); echo "more at $1 $2"; adb shell input tap $1 $2; settle 1; shot "real_up_more"
size 740 360; real; shot "real_side"
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s LiveBarLook:V AndroidRuntime:E | tail -n 80
