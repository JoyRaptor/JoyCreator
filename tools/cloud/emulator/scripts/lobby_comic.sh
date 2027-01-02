# The lobby as one page of panels (owner, 2027-01-01). Day one, every panel in and back, a corner in and back, a painting
# made and seen on the page, Joybot's five small places, sideways, big text, a small phone, a Fold. The flying, the
# parallax and the depth bench are drawn by ComicPageTest: this screen is too slow to film them.
NEW_LOBBY=1
. "$HERE_LIB/lib_app.sh"
# dump: what is on the screen now. lib.sh's keeps the last list when a moving picture stops the new one, and a tap then goes
# where a button used to be.
dump() {
    local i
    for i in 1 2 3 4; do
        adb shell "rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml" >/dev/null 2>&1
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q "<node" /tmp/ui.xml && return 0
        sleep 1
    done
    : > /tmp/ui.xml
}
ORIG_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
trap 'adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"; adb shell settings put system user_rotation "${ORIG_ROT:-0}"; adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset' EXIT
where() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r' | grep -oE "[A-Za-z]+ t[0-9]+" | head -1; }
# middle <label>: "x y" of the view with this label
middle() { dump; python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1" 0 | head -1; }
# on the page itself: the main screen, its panels there, nothing open over it
home() { where | grep -q MainActivity || return 1; dump; grep -q "MusicScape: " /tmp/ui.xml && ! grep -q "Advanced voice" /tmp/ui.xml && ! grep -q "overlay_fragment_container" /tmp/ui.xml; }
back_home() { for _ in 1 2 3 4; do home && return 0; key 4; settle 3; done; home || { echo "FAIL not back on the page: $(where)"; shot not_back; launch_app; settle 5; return 1; }; }
OUT="${OUT:-$PWD/emu-out}"
# page_shot <name>: a picture, and a fault when it is not of the page (the app went down, another screen is in front)
page_shot() { home || echo "FAIL $1 is not the page: $(where)"; shot "$1"; }

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
shot day_one
# the paint in JoyBrush's panel runs when the page comes to the front; it rests while Android's animations are off
adb shell settings put global animator_duration_scale 1
P=$(middle "Library: All"); [ -n "$P" ] && { adb shell input tap $P; settle 6; key 4; settle 4; }
for n in 1 2 3 4 5; do shot drip_$n; sleep 2; done
adb shell settings put global animator_duration_scale 0

# each room, in and out
for room in "Library: All" "Studio: Edit" "Capture: Screen" "JoyBrush: Flowing" "Avatar: Bring" "TitleScreen: Film" "Sprite Lab: Make" "MusicScape: See"; do
    P=$(middle "$room"); [ -n "$P" ] || { echo "FAIL no panel $room"; continue; }
    adb shell input tap $P; settle 8
    for _ in 1 2 3 4; do home || break; settle 5; done      # a slow machine still has the last room to put away
    if [ "${room%%:*}" = Capture ]; then grep -q "Advanced voice" /tmp/ui.xml && echo "ok   $room -> its first page" || echo "FAIL $room has no first page"
    elif [ "${room%%:*}" = "Sprite Lab" ] && adb logcat -d -s SpriteLab | grep -q "nothing on this phone picks"; then echo "NOTE $room: this machine has no picker for pictures, so it closed again"
    else home && echo "FAIL $room opened nothing" || echo "ok   $room -> $(where)"; fi
    shot "in_$(echo "$room" | cut -d: -f1 | tr -d ' ')"; back_home
done
settle 30; back_home                                       # MusicScape takes a slow machine a long time to put away
shot after_rooms

# Portal: no such room in this version, and then with a computer it once knew
P=$(middle "Portal: "); [ -n "$P" ] && { adb shell input tap $P; sleep 1; shot portal_not_here; settle 3; back_home; }
python3 - /tmp/wall.png <<'PY'          # a made-up wallpaper: an evening sky over three hills
import math, struct, sys, zlib
w, h = 640, 400
rows = []
for y in range(h):
    row = bytearray([0])
    for x in range(w):
        t = y / h
        p = (int(40 + 190 * t), int(40 + 70 * t), int(110 + 60 * t))
        if (x - 430) ** 2 + (y - 170) ** 2 < 2300: p = (255, 214, 150)
        for k, c in enumerate(((92, 52, 130), (54, 36, 98), (24, 20, 58))):
            if y > 220 + k * 55 + 26 * math.sin(x / (70 - k * 14) + k * 2): p = c
        row += bytes(p)
    rows.append(bytes(row))
def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
open(sys.argv[1], "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(b"".join(rows))) + chunk(b"IEND", b""))
PY
adb push /tmp/wall.png /data/local/tmp/wall.png >/dev/null; adb shell chmod 644 /data/local/tmp/wall.png
adb shell "run-as $PKG sh -c 'mkdir -p no_backup/lobby_portal; cat /data/local/tmp/wall.png > no_backup/lobby_portal/wall.jpg; printf \"Claude test PC\" > no_backup/lobby_portal/name; ls -l no_backup/lobby_portal'"

# Joybot and his five places
tap_text "=Joybot"; settle 5; shot joybot
for w in Setup Bits Remote Detect Packs; do
    wait_for "=$w" 15 >/dev/null 2>&1                     # they come in while he types
    tap_text "=$w" >/dev/null 2>&1 || { echo "FAIL Joybot has no $w"; continue; }
    settle 4; echo "ok   Joybot $w -> $(where)"; shot "joybot_$w"; back_home; tap_text "=Joybot"; settle 4
done
key 4; settle 2; back_home

# a painting, made from the corner
P=$(middle "JoyBrush: New")
adb shell input tap $P; settle 20
for k in 1 2 3 4 5; do swipe $((250 + k * 90)) 700 $((350 + k * 80)) 1500 250; done
shot painted; where
back_home; settle 2; shot with_a_painting

# the swipe down is still the search; the sizes
swipe 540 900 540 1700 200; settle 3; shot search; key 4; settle 1; key 4; settle 2; back_home
adb shell am force-stop "$PKG"; launch_app; settle 12        # Detect, opened above, takes the app down when the phone turns
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; settle 6; page_shot sideways
adb shell settings put system user_rotation 0; settle 5
adb shell settings put system font_scale 1.5; settle 6; page_shot big_text
adb shell settings put system font_scale 1.0; settle 4
adb shell wm size 720x1280; adb shell wm density 320; settle 7; page_shot small_phone
adb shell wm size 1768x2208; adb shell wm density 420; settle 7; page_shot fold_open
adb shell wm size 904x2316; adb shell wm density 420; settle 7; page_shot fold_cover
adb shell wm size reset; adb shell wm density reset; settle 5
adb logcat -d | grep -q "dequeueBuffer failed" && echo "NOTE this phone's own graphics failed on the way: its pictures may be old ones, run it again"
adb logcat -d -s AndroidRuntime:E | head -60
