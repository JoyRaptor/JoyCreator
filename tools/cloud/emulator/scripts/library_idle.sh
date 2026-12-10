# BOT2-e diagnosis (12-10): on the Note 9 `uiautomator dump` in the new Library says "could not get idle state"
# (phone queue 240). Which view keeps it busy? Seed a picture so the grid has a card, open the Library (library-new),
# try a dump; list the views that are drawing every frame (dumpsys gfxinfo frame counts across 3 s); then switch
# Android's animator scale to 0 and dump again, then put it back. Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$1" | tee -a "$OUT/result.txt"; }
try_dump() {   # try_dump <tag>: 1 if uiautomator could dump the screen
    adb shell rm -f /sdcard/li.xml
    local r; r=$(adb shell "uiautomator dump /sdcard/li.xml" 2>&1 | tr -d '\r')
    echo "$1: $r"
    adb shell "cat /sdcard/li.xml" > "$OUT/$1.xml" 2>/dev/null
    grep -q "<node" "$OUT/$1.xml"
}
frames() { adb shell "dumpsys gfxinfo $PKG" | grep -m1 "Total frames rendered" | tr -d '\r'; }

seed_picture_project >/dev/null 2>&1 || true
adb shell am force-stop "$PKG"; settle 2
adb shell am start -W -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library-new >/dev/null
settle 10
shot library
a=$(frames); settle 3; b=$(frames)
say "frames drawn in 3 s on an untouched Library: '$a' -> '$b'"
if try_dump normal; then say "DUMP OK with animations on"; else say "DUMP FAILED with animations on"; fi
adb shell "dumpsys activity top" > "$OUT/top.txt"
grep -n -i "joybot\|orb\|lottie\|clip\|anim" "$OUT/top.txt" | head -30
adb shell settings put global animator_duration_scale 0
settle 3
a=$(frames); settle 3; b=$(frames)
say "frames drawn in 3 s with animator scale 0: '$a' -> '$b'"
if try_dump scale0; then say "DUMP OK with animator scale 0"; else say "DUMP FAILED with animator scale 0"; fi
adb shell settings put global animator_duration_scale 1
# hide the Joybot orb (tag joybot_button) is not possible from adb; instead record which views carry it
grep -n "joybot" "$OUT/top.txt" | head -5
echo "LIBRARY_IDLE: diagnostic done"
