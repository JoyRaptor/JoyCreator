# The omnibar's player keys (PortalPlayerSign), no computer: YouTube, VLC and the others in one order, touched, on its
# side, small and with large letters. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

size() { adb shell wm size $(($1 * 2))x$(($2 * 2)); adb shell wm density 320; settle 3; }
bar() {
    adb shell am force-stop "$PKG"
    adb shell am start -W -n "$PKG/cc.joycreator.portal.OmnibarLookActivity" "$@" >/dev/null; settle 4
}
drag() { adb shell input swipe "$1" "$2" "$3" "$4" "${5:-400}"; settle 1; }
at() { python3 - "$1" <<'PY'
import sys, xml.etree.ElementTree as ET, re
for n in ET.parse("/tmp/ui.xml").iter("node"):
    if (n.get("content-desc") or n.get("text") or "") == sys.argv[1]:
        x = list(map(int, re.findall(r"\d+", n.get("bounds"))))
        print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2)
        break
PY
}

through_intro
adb logcat -c
size 360 740
for p in "youtube YouTube" "vlc VLC" "netflix Netflix" "mpchc MPC-HC" "kodi Kodi" "spotify Spotify"; do
    set -- $p
    bar -e page APP -e profile $1 -e name $2; shot "up_$1"
done
bar -e page APP -e profile youtube -e name YouTube -e screen busy; dump; shot "up_youtube_busy"
set -- $(at "Play or pause"); echo "play at $1 $2"; Y=$2
adb shell input swipe $1 $Y $1 $Y 3000 & sleep 1.2; shot "play_touched"; wait $!
drag 560 $Y 120 $Y; shot "youtube_scrolled"; drag 560 $Y 120 $Y; shot "youtube_scrolled_more"
bar -e page MEDIA; shot "up_media"
size 320 600; bar -e page APP -e profile youtube -e name YouTube; shot "small_youtube"
adb shell settings put system font_scale 1.5; size 360 740; bar -e page APP -e profile youtube -e name YouTube; shot "large_youtube"
adb shell settings put system font_scale 1.0
size 740 360; bar -e page APP -e profile youtube -e name YouTube; shot "side_youtube"
adb logcat -d -s OmnibarLook AndroidRuntime | tail -20
adb shell wm size reset; adb shell wm density reset
