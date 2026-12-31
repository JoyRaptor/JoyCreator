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
adb shell settings put secure show_ime_with_hard_keyboard 1
# On the omnibar, by the thumb: keys away and keys out, and at the very foot without it.
up() { dump; set -- $(at "Enter"); echo "row at $1 $2"; adb shell input swipe 300 $2 300 $(($2 - 260)) 120; settle 4; }
size 360 740; open; settle 4; shot "bar_on_the_omnibar"
up; shot "bar_over_the_keyboard"; dump
set -- $(at "Studio. Go"); adb shell input tap $1 $2; settle 1; shot "names_over_the_keyboard"
open -e over yes; shot "tall_picture"; up; shot "tall_picture_keyboard"
open -e omni no; shot "bar_at_the_foot"
size 412 846; open; settle 4; shot "bigger_phone"; up; shot "bigger_phone_keyboard"
adb shell settings put system font_scale 1.5; size 320 600; open; settle 4; shot "small_large"; up; shot "small_large_keyboard"
adb shell settings put system font_scale 1.0
size 360 740; open; shot "bar"
set -- $(at "Studio. Go"); echo "name at $1 $2"; adb shell input tap $1 $2; settle 1; shot "names"
dump; set -- $(at "Bedroom"); echo "row at $1 $2"; adb shell input tap $1 $2; settle 1; shot "names_tapped"
open; loud
set -- $(at "Its sound"); X=$1; Y=$2; echo "ear at $X $Y"
adb shell "input motionevent DOWN $X $Y; input motionevent MOVE $X $((Y + 40)); input motionevent MOVE $X $((Y + 60)); input motionevent MOVE $X $((Y + 130))"
settle 1; shot "quieter"; adb shell input motionevent UP $X $((Y + 130)); loud
adb shell "input motionevent DOWN $X $Y; input motionevent MOVE $X $((Y - 25)); input motionevent MOVE $X $((Y - 45)); input motionevent MOVE $X $((Y - 60))"
settle 1; shot "louder"; adb shell input motionevent UP $X $((Y - 60)); loud
settle 2; shot "light_gone"
open          # the ear is off again: while it is on, the buttons are the phone's own
adb shell "input keyevent KEYCODE_VOLUME_UP; input keyevent KEYCODE_VOLUME_UP"; shot "buttons_far"
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do adb shell input keyevent KEYCODE_VOLUME_DOWN; done; shot "buttons_far_silent"
settle 3; shot "buttons_light_gone"
open -e over yes; shot "over_a_picture"
open -e hint yes; shot "hint"
adb shell input keyevent KEYCODE_VOLUME_UP; settle 1; shot "heard_here_phone_own"
# The real page, the engine a stub: where its bar, lists and light stand.
real() { adb shell am force-stop "$PKG"; adb shell am start -W -n "$PKG/cc.joycreator.portal.PortalScreenActivity" --es to pc --es name "'Studio laptop'" >/dev/null; sleep 1.5; }
size 360 740; real; shot "real_up"; settle 4; shot "real_up_later"
adb shell input tap 360 180; sleep 1; dump; shot "real_up_tapped"
set -- $(at "More"); echo "more at $1 $2"; adb shell input tap $1 $2; settle 1; shot "real_up_more"
size 740 360; real; shot "real_side"
size 740 360; open; adb shell input keyevent KEYCODE_VOLUME_UP; shot "side_buttons_far"
open -e hint yes; shot "side_hint"
adb shell input keyevent KEYCODE_VOLUME_UP; settle 1
set -- $(at "Studio. Go"); adb shell input tap $1 $2; settle 2; shot "side_names"
adb shell settings put system font_scale 1.5; size 320 600; open; adb shell input keyevent KEYCODE_VOLUME_UP; shot "small_large_buttons_far"
open -e hint yes; shot "small_large_hint"
set -- $(at "Studio. Go"); adb shell input tap $1 $2; settle 2; shot "small_large_names"
adb shell settings put system font_scale 1.0
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s LiveBarLook:V AndroidRuntime:E | tail -n 160
