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
open -e hint yes; shot "hint"
size 740 360; open -e hint yes; shot "side_hint"
set -- $(at "Studio. Go"); adb shell input tap $1 $2; settle 2; shot "side_names"
adb shell settings put system font_scale 1.5; size 320 600; open -e hint yes; shot "small_large_hint"
set -- $(at "Studio. Go"); adb shell input tap $1 $2; settle 2; shot "small_large_names"
adb shell settings put system font_scale 1.0
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s LiveBarLook:V AndroidRuntime:E | tail -n 40
