# The keys under a locked computer's picture (debug LockLookActivity), in every state. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

size() { adb shell wm size $(($1 * 2))x$(($2 * 2)); adb shell wm density 320; settle 3; }
open() { adb shell am force-stop "$PKG"; adb shell am start -W -n "$PKG/cc.joycreator.portal.LockLookActivity" --es at "$1" >/dev/null; settle 3; }
press() {
    dump
    set -- $(python3 - "$1" <<'PY'
import sys, xml.etree.ElementTree as ET, re
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if (n.get("content-desc") or n.get("text")) == sys.argv[1]:
        x = list(map(int, re.findall(r"\d+", n.get("bounds"))))
        print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2)
        break
PY
)
    echo "press at $1 $2"; adb shell input tap $1 $2; settle 0.4
}
through_intro
adb shell settings put secure show_ime_with_hard_keyboard 1 || true
adb logcat -c
size 360 740; open OPEN; shot "open"
for k in 1 5 9 0; do press $k; done; shot "four_keys"
press Backspace; press Enter; shot "after_enter"
press Letters; settle 2; shot "letters"; adb shell input text "abc"; settle 1; shot "letters_typed"
for s in TAKEN ASKING OFF LATER; do open $s; shot "$s"; done
size 740 360; open OPEN; press 7; press 3; shot "side"
open OFF; shot "side_off"
adb shell settings put system font_scale 1.5; size 320 600; open OPEN; shot "small_large"; open ASKING; shot "small_large_asking"; open LATER; shot "small_large_later"
adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset
adb logcat -d -s LockLook:V AndroidRuntime:E | tail -n 40
