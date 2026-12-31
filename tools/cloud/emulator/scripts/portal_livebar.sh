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
held() { adb shell input motionevent DOWN $X $Y; settle .5; shot "$1"; }
to() { adb shell "input motionevent MOVE $((X + $2)) $((Y + $3)); input motionevent MOVE $((X + $2 * 2)) $((Y + $3 * 2))"; settle .4; shot "$1"; LX=$((X + $2 * 2)); LY=$((Y + $3 * 2)); }
up() { adb shell input motionevent UP $LX $LY; loud; }
ear() { open -e loud $1; set -- $(at "Its sound"); X=$1; Y=$2; LX=$X; LY=$Y; echo "ear at $X $Y"; }
slides() {
    ear 1; held "$1_quiet_touched"; to "$1_quiet_louder" 40 0; to "$1_quiet_full" 200 0; up
    ear 7; held "$1_middle_touched"; to "$1_middle_louder" 25 0; to "$1_middle_silent" -120 0; up
    ear 15; held "$1_loud_touched"; to "$1_loud_quieter" -30 0; to "$1_loud_silent" -120 0; up
}
size 360 740; slides up
ear 7; adb shell input motionevent DOWN $X $Y; to "up_begun_upward" 0 -14; to "up_begun_upward_most" 0 -30; up
ear 7; adb shell input motionevent DOWN $X $Y; to "up_begun_downward" 0 35; to "up_begun_downward_silent" 0 90; up; settle .3; shot "up_let_go"; settle 2; shot "up_light_gone"
ear 7; adb shell input tap $X $Y; settle 1; dump; at "Its sound"; grep -o 'content-desc="Its sound[^"]*"\|content-desc="[^"]*sound[^"]*"' /tmp/ui.xml; shot "up_tapped"; loud
open; set -- $(at "Studio. Go"); adb shell input tap $1 $2; settle 1; shot "up_names"
open; adb shell "input keyevent KEYCODE_VOLUME_UP; input keyevent KEYCODE_VOLUME_UP"; shot "up_buttons"
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do adb shell input keyevent KEYCODE_VOLUME_DOWN; done; shot "up_buttons_silent"
settle 3; shot "up_buttons_gone"
open -e hint yes -e loud 7; shot "up_hint"
size 740 360; slides side
open; adb shell input keyevent KEYCODE_VOLUME_UP; shot "side_buttons"
open -e hint yes -e loud 7; shot "side_hint"
adb shell settings put system font_scale 1.5; size 320 600; slides small
open; adb shell input keyevent KEYCODE_VOLUME_UP; shot "small_buttons"
open -e hint yes -e loud 7; shot "small_hint"
adb shell settings put system font_scale 1.0
# The real page, the engine a stub: its bar along the top, and its lists down from there.
real() { adb shell am force-stop "$PKG"; adb shell am start -W -n "$PKG/cc.joycreator.portal.PortalScreenActivity" --es to pc --es name "'Studio laptop'" >/dev/null; sleep 1.5; }
size 360 740; real; shot "real_up"
adb shell input tap 360 180; sleep 1; dump; set -- $(at "More"); echo "more at $1 $2"; adb shell input tap $1 $2; settle 1; shot "real_up_more"
size 740 360; real; shot "real_side"
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s LiveBarLook:V AndroidRuntime:E | tail -n 80
