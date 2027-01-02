# Capture's first page (owner, 2027-01-01): what the red corner shows until something there was picked, each way to film from
# it, and that the corner then goes straight back to the one picked. Joybot's own round is in ComicPageTest.
. "$HERE_LIB/lib_app.sh"
trap 'adb shell settings put system accelerometer_rotation 1; adb shell settings put system user_rotation 0; adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset' EXIT
where() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r' | grep -oE "[A-Za-z]+ t[0-9]+" | head -1; }
# middle <label>: "x y" of the view with this label
middle() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
# on the page itself: the main screen, its panels there, nothing open over it
home() { where | grep -q MainActivity || return 1; dump; grep -q "MusicScape: " /tmp/ui.xml && ! grep -q "overlay_fragment_container" /tmp/ui.xml; }
back_home() { for _ in 1 2 3 4; do home && return 0; key 4; settle 3; done; home || { echo "FAIL not back on the page: $(where)"; shot not_back; launch_app; settle 5; return 1; }; }
OUT="${OUT:-$PWD/emu-out}"

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
# Capture: what it can do, until something there was picked; then its corner goes straight back to that; held, the page again
corner() { P=$(middle "Capture: Record"); [ -n "$P" ] && adb shell input tap $P; settle 9; }
back_home; corner; shot capture_first
P=$(middle "Voice: Flag"); [ -n "$P" ] && { adb shell input tap $P; settle 12; echo "ok   Voice -> $(where)"; shot capture_voice; } || echo "FAIL no Voice on Capture's first page"
back_home; corner; dump; grep -q "Voice: Flag" /tmp/ui.xml && echo "FAIL the first page came a second time" || echo "ok   the corner goes straight to the voice recorder"
shot capture_again; back_home
for way in "On its own: Waits" "Both sides: Front" "Teleprompter: Read" "Film together: Up" "Screen: Your" "Just film: The"; do
    P=$(middle "Capture: Record"); [ -n "$P" ] && swipe $P $P 1100; settle 6
    P=$(middle "$way"); [ -n "$P" ] || { echo "FAIL no $way"; back_home; continue; }
    adb shell input tap $P; settle 12; echo "ok   $way -> $(where)"; shot "capture_$(echo "$way" | cut -d: -f1 | tr -d ' ')"; back_home
done
shot after

# the page at other sizes
at() {
    settle 8; back_home; P=$(middle "Capture: Record"); [ -n "$P" ] && swipe $P $P 1100; settle 7
    dump; grep -q "Voice: Flag" /tmp/ui.xml && echo "ok   the page, $1" || echo "FAIL no page, $1: $(where)"
    shot "first_$1"; key 4; settle 3; home && echo "ok   Back closes it, $1" || echo "FAIL Back did not close it, $1"
}
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; at sideways
adb shell settings put system user_rotation 0; adb shell settings put system font_scale 1.5; at big_text
adb shell settings put system font_scale 1.0
adb shell wm size 720x1280; adb shell wm density 320; at small_phone
adb shell wm size 1768x2208; adb shell wm density 420; at fold_open
adb shell wm size 904x2316; adb shell wm density 420; at fold_cover
adb shell wm size reset; adb shell wm density reset; settle 5
adb logcat -d -s AndroidRuntime:E | head -60
