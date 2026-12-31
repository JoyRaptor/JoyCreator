# The live screen's omnibar on its own, no computer (debug OmnibarLookActivity): upright, on its side, large text, the
# box and the keyboard. What it would send is in the log. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

words() { python3 - <<'PY'
import xml.etree.ElementTree as ET
print(" | ".join((n.get("text") or n.get("content-desc"))[:40] + n.get("bounds") for n in ET.parse("/tmp/ui.xml").iter("node")
                 if n.get("text") or n.get("content-desc")))
PY
}
see() { settle "${2:-2}"; shot "$1"; dump; echo "== $1"; words; }
size() { W=$1; H=$2; adb shell wm size $((W * 2))x$((H * 2)); adb shell wm density 320; settle 3; }
bar() {
    adb shell am force-stop "$PKG"
    adb shell am start -W -n "$PKG/cc.joycreator.portal.OmnibarLookActivity" "$@" >/dev/null; settle 4
}
row() { echo $((H * 2 - 2 * (30 + 23) - ${LOW:-0})); }
drag() { adb shell input swipe "$1" "$2" "$3" "$4" "${5:-120}"; settle 1; }

through_intro
adb shell settings put secure show_ime_with_hard_keyboard 1
adb logcat -c
size 360 740
for p in KEYS MEDIA PC NAV TASKBAR FAVORITES; do bar -e page $p; see "up_$p"; done
for p in "blender Blender" "photoshop Photoshop" "zbrush ZBrush" "claudecode Claude"; do
    set -- $p
    bar -e page APP -e profile $1 -e name $2; see "up_app_$1"
done
Y=$(($(python3 - <<'PY'
import xml.etree.ElementTree as ET, re
b = [n.get("bounds") for n in ET.parse("/tmp/ui.xml").iter("node") if (n.get("text") or n.get("content-desc") or "") in ("Enter", "Esc")]
x = list(map(int, re.findall(r"\d+", b[0]))) if b else [0, 1300, 0, 1392]
print((x[1] + x[3]) // 2)
PY
)))
echo "row at $Y"
bar -e page KEYS; tap 562 $Y; see "up_peeking_touched"
bar -e page APP -e profile claudecode -e name Claude
drag 500 $Y 150 $Y 400; see "up_row_scrolled"
drag 150 $Y 500 $Y 80; see "up_after_flick"
bar -e page KEYS
drag 300 $Y 300 $((Y - 260)); see "up_keyboard_out" 4
adb shell input text "Hello%sthere"; see "up_words_in_the_box"
adb shell input keyevent 66; see "up_after_enter"
# Where the row stands now, over the keyboard.
over() { python3 - <<'PY'
import xml.etree.ElementTree as ET, re
b = [n.get("bounds") for n in ET.parse("/tmp/ui.xml").iter("node") if (n.get("text") or n.get("content-desc") or "") in ("Enter", "Esc", "Stop")]
x = list(map(int, re.findall(r"\d+", b[0]))) if b else [0, 730, 0, 822]
print((x[1] + x[3]) // 2)
PY
}
K=$(over); echo "row over the keyboard at $K"
drag 300 $K 300 $((K + 300)); see "up_keyboard_away" 3
bar -e page APP -e profile claudecode -e name Claude
drag 300 $Y 300 $((Y - 260)); see "up_box_empty" 4
adb shell input text "Hello%sthere"; see "up_box_words"
adb shell input keyevent 66; see "up_box_after_enter"
adb shell settings put system font_scale 1.5
bar -e page KEYS; see "large_keys"
bar -e page APP; see "large_app"
adb shell settings put system font_scale 1.0
size 740 360
for p in KEYS APP TASKBAR; do bar -e page $p; see "side_$p"; done
for p in KEYS TASKBAR; do bar -e page $p -e screen FFFFFF -e icons yes; see "side_white_$p"; done
for p in KEYS TASKBAR APP; do bar -e page $p -e screen busy -e same yes -e icons yes; see "side_busy_$p"; done
bar -e page APP -e side right -e screen FFFFFF; see "side_right"
# The arrow puts it away and changes no row: "put away" once for each side in the log, and Keys stays Keys.
for side in left right; do
    bar -e page KEYS -e side $side; dump
    A=$(python3 - <<'PY'
import xml.etree.ElementTree as ET, re
b = [n.get("bounds") for n in ET.parse("/tmp/ui.xml").iter("node") if n.get("content-desc") == "Put the omnibar away"]
x = list(map(int, re.findall(r"\d+", b[0]))) if b else [0, 0, 0, 0]
print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2, x[2] - x[0], x[3] - x[1])
PY
)
    echo "arrow $side at $A"; set -- $A
    tap $1 $2; see "side_arrow_$side"
done
bar -e page KEYS -e press Ctrl -e screen busy; see "side_armed"
bar -e page KEYS -e press Ctrl,Ctrl,Shift -e screen busy; see "side_locked"
adb shell settings put system font_scale 1.5
for p in KEYS APP TASKBAR; do bar -e page $p -e screen busy -e same yes -e icons yes; see "side_large_$p"; done
bar -e page KEYS -e press Ctrl; see "side_large_armed"
adb shell settings put system font_scale 1.0
bar -e page KEYS -e screen busy
drag 300 610 300 350; see "side_keyboard_out" 4
adb shell input text "Hello%sthere"; see "side_keyboard_words"
bar -e tab yes -e screen FFFFFF; see "side_tab_white"
bar -e tab yes; see "side_tab_gray"
size 360 740
bar -e page KEYS -e press Ctrl; see "armed_ctrl"
bar -e page KEYS -e press Ctrl,Ctrl,Shift; see "locked_ctrl_armed_shift"
bar -e page KEYS -e press Win; see "armed_win"
bar -e page KEYS -e press Fn; see "fn"
bar -e page APP -e profile blender -e name Blender -e press Orbit; see "app_orbit_lit"
bar -e page APP -e profile obs -e name "OBS\\ Studio" -e press Live; see "sure"
bar -e page TASKBAR -e icons yes; see "taskbar_icons"
bar -e page TASKBAR -e icons yes -e open 2; see "taskbar_two"
bar -e page TASKBAR -e icons yes -e same yes -e folders pink; see "taskbar_pink_folders"
bar -e page TASKBAR -e icons yes; drag 500 $Y 150 $Y 400; see "taskbar_further"
bar -e page TASKBAR -e icons yes -e same yes; see "taskbar_same"
bar -e page FAVORITES -e icons yes -e favs 3; see "favorites_three"
for p in list programs key change; do bar -e page APP -e sheet $p; see "sheet_$p"; done
adb shell settings put system font_scale 1.5
bar -e page KEYS -e press Ctrl; see "large_armed"
bar -e page TASKBAR -e icons yes; see "large_taskbar"
bar -e page APP -e profile claudecode -e name Claude; see "large_claude"
bar -e page KEYS -e press Ctrl,Ctrl,Shift; see "large_locked"
bar -e page FAVORITES; see "large_favorites"
adb shell settings put system font_scale 1.0
# The names shrink into dots, and a touch brings them back; pink names; the sign over Enter: the keyboard first, then where typing goes.
bar -e page KEYS; settle 4; see "names_as_dots"
bar -e page KEYS -e pink yes; adb shell input tap 300 $Y; shot "names_pink_and_light"; settle 4; see "names_pink_dots"
bar -e page KEYS -e light rings; adb shell input tap 300 $Y; shot "light_rings"
# The words in place of the names come and go softly: a short film, as no picture shows that.
adb shell settings put global animator_duration_scale 1; bar -e page KEYS; settle 3
adb shell screenrecord --time-limit 7 /sdcard/words.mp4 & sleep 1.5
adb shell input tap 300 $Y; sleep 1.6; adb shell input tap 640 $Y; wait $!; settle 1
adb pull /sdcard/words.mp4 "$OUT/film_words.mp4" >/dev/null || echo "no film"
adb shell settings put global animator_duration_scale 0
sign() { python3 - <<'PY'
import xml.etree.ElementTree as ET, re
b = [n.get("bounds") for n in ET.parse("/tmp/ui.xml").iter("node") if re.match("Show the keyboard|Typing waits|Each key goes", n.get("content-desc") or "")]
x = list(map(int, re.findall(r"\d+", b[0]))) if b else [0, 0, 0, 0]
print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2)
PY
}
bar -e page KEYS; dump; set -- $(sign); echo "sign at $1 $2"
adb shell input tap $1 $2; settle 1; shot "sign_first_touch"; settle 3; see "sign_keyboard_out"
set -- $(sign); echo "sign at $1 $2"; adb shell input tap $1 $2; settle 1; shot "sign_other_way"
bar -e page KEYS -e screen FFFFFF; dump; set -- $(sign); adb shell input tap $1 $2; settle 1; shot "message_on_white"; settle 1; shot "message_on_white_later"
bar -e page KEYS -e screen busy; dump; set -- $(sign); adb shell input tap $1 $2; settle 1; shot "message_on_busy"
bar -e page KEYS; dump; set -- $(sign); adb shell input tap $1 $2; settle 4; set -- $(sign)
arrow() { python3 - <<'PY'
import xml.etree.ElementTree as ET, re
b = [n.get("bounds") for n in ET.parse("/tmp/ui.xml").iter("node") if n.get("content-desc") == "Hide the keyboard"]
x = list(map(int, re.findall(r"\d+", b[0]))) if b else [0, 0, 0, 0]
print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2)
PY
}
dump; set -- $(arrow); echo "arrow at $1 $2"; adb shell input tap $1 $2; settle 4; see "arrow_hid_the_keyboard"
size 740 360
bar -e page KEYS -e screen busy; settle 4; see "side_dots_busy"
bar -e page KEYS -e screen FFFFFF; settle 4; see "side_dots_white"
bar -e page KEYS -e screen FFFFFF -e pink yes; see "side_pink_white"
size 412 892; bar -e page APP; see "big_app"
size 1280 800; bar -e page APP; see "tablet_app"
# Below another phone's screen: Back, Home, Recent and the keyboard.
size 412 892; bar -e phone yes; see "phone_keys"
said() { python3 - "$1" <<'PY'
import sys, xml.etree.ElementTree as ET, re
b = [n.get("bounds") for n in ET.parse("/tmp/ui.xml").iter("node") if n.get("content-desc") == sys.argv[1]]
x = list(map(int, re.findall(r"\d+", b[0]))) if b else [0, 0, 0, 0]
print((x[0] + x[2]) // 2, (x[1] + x[3]) // 2)
PY
}
set -- $(said Home); echo "home at $1 $2"; adb shell input swipe $1 $2 $1 $2 4000 & sleep 1.5; shot "phone_home_held"; wait $!; adb shell input tap $1 $2; sleep .15; shot "phone_home_touched"
set -- $(said "Show the keyboard"); echo "keyboard at $1 $2"; adb shell input tap $1 $2; settle 2; see "phone_keyboard_out"
size 320 640; bar -e phone yes; see "phone_keys_small"
size 740 360; bar -e phone yes; see "phone_keys_side"
adb shell wm size reset; adb shell wm density reset
adb logcat -d -s OmnibarLook:V AndroidRuntime:E | tail -n 60
