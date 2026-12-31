# Joy Portal: Joybot's badge opens his chat with what the page can set in it (portal/LOOK.md, "What Joybot can set").
# The stub engine on x86: its devices are pretend. Run on phone33: the WebView of Android 10 images is too old for Portal,
# which says so and closes. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

words() { python3 - <<'PY'
import xml.etree.ElementTree as ET
out = []
for n in ET.parse("/tmp/ui.xml").iter("node"):
    t = n.get("text") or n.get("content-desc")
    if t: out.append(t[:90] + (" [on]" if n.get("checked") == "true" else ""))
print(" | ".join(out))
PY
}
see() { settle "${2:-3}"; shot "$1"; dump; echo "== $1"; adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; words; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q PortalActivity; }
# A new emulator's Google services restart once, and Android closes every app that uses them: then it is opened again.
portal() {
    for try in 1 2 3; do
        adb shell am force-stop "$PKG"
        adb shell su 0 am start -n "$PKG/cc.joycreator.portal.PortalActivity" >/dev/null 2>&1 \
            || adb shell am start -n "$PKG/cc.joycreator.portal.PortalActivity" >/dev/null
        settle 12
        if front; then settle 10; front && return; fi        # and still there after those services came back
        echo "Portal is not in front, try $try"; sleep 20
    done
    shot "no_portal"; echo "FAIL: Portal is not in front"; adb shell dumpsys package com.google.android.webview | grep -m1 versionName; exit 1
}
down() { adb shell input swipe $((W * 2 - 120)) $((H * 13 / 10)) $((W * 2 - 120)) $((H * 7 / 10)) 500; settle 2; }
badge() { tap $((W * 2 - 88)) "${1:-140}"; settle 5; }
size() { W=$1; H=$2; adb shell wm size $((W * 2))x$((H * 2)); adb shell wm density 320; settle 3; }

through_intro
adb logcat -c
for s in "412 892" "360 740" "1280 800"; do
    size $s
    n="${W}x${H}"
    portal
    see "${n}_room" 1
    badge
    see "${n}_chat"
    tap_text "Stay connected"; see "${n}_stay_touched" 5
    tap_text "Make Desk computer"; see "${n}_friend_asked"
    tap_text "Keep it mine"
    tap_text "Forget"; see "${n}_forget_asked"
    tap_text "DESKTOP-4F2K"; see "${n}_forget_one_unticked"
    tap_text "Keep it"; see "${n}_kept"
    tap_text "All settings"; see "${n}_all"
    tap_text "My copies go"; see "${n}_all_copies"
    tap_text "=‹  Back"; see "${n}_back"
    tap_text "All settings"; down; see "${n}_all_down"
    tap_text "Look and design"; see "${n}_design" 6
done
size 360 740
adb shell settings put system font_scale 1.5
portal; badge; see "large_text"; tap_text "Forget"; see "large_text_forget_asked"; tap_text "Keep it"
down; see "large_text_down"; tap_text "All settings"; see "large_text_all"
adb shell settings put system font_scale 1.0
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s Portal:V RoomChat:I AndroidRuntime:E | tail -n 60
