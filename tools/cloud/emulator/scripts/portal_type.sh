# Portal's typing screen at several sizes (stub engine on x86): upright and on its side, keyboard shut and open, large text.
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
adb shell wm size 720x1480; adb shell settings put system font_scale 1.5
open_type
shot 360x740_large_text
adb shell settings put system font_scale 1.0
adb shell wm size reset; adb shell wm density reset
