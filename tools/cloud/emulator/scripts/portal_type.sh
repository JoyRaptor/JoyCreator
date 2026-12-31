# Portal's typing screen at several sizes (stub engine on x86): upright and on its side, keyboard shut and open, large text.
. "$HERE_LIB/lib_app.sh"
open_type() {
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/cc.joycreator.portal.PortalTypeActivity" --es to pc --es name "'Studio laptop'" >/dev/null
    settle 5
}
adb shell settings put secure show_ime_with_hard_keyboard 1 || true
for size in 360x740 412x892 600x960 740x360 892x412 960x600; do
    w=${size%x*}; h=${size#*x}
    # density 320: two pixels to a dp
    adb shell wm size $((w * 2))x$((h * 2)); adb shell wm density 320
    open_type
    shot "${size}"
    adb shell input text "Warmer%seyes"
    settle 2
    shot "${size}_typed"
    adb shell input keyevent 4
    settle 2
    shot "${size}_keyboard_shut"
done
# Written first and then sent: the sign over Enter, tapped with the keyboard out.
adb shell wm size 720x1480; open_type; dump
set -- $(python3 - <<'PY'
import xml.etree.ElementTree as ET, re
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if (n.get("content-desc") or "").startswith(("Typing waits", "Each key goes", "Show the keyboard")):
        x = list(map(int, re.findall(r"\d+", n.get("bounds"))))
        print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2)
        break
PY
)
echo "sign at $1 $2"; adb shell input tap $1 $2; settle 1; shot "360x740_other_way"
adb shell input text "Warmer%seyes"; settle 2; shot "360x740_other_way_typed"
adb shell input swipe 360 500 420 560 2500 & sleep 1.2; shot "360x740_trackpad_touched"; wait $!
adb shell wm size 720x1480; adb shell settings put system font_scale 1.5
open_type
shot 360x740_large_text
adb shell settings put system font_scale 1.0
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s AndroidRuntime:E | tail -n 40
