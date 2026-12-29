# FR2-d (12-23): the Space page says how many recordings are kept only inside the app, where uninstalling would delete them.
# Steps: Space with no takes (no line); then one take in files/FadCam (the line, one recording); then two more in files/Joy Creator
# and two files that are not takes (three recordings).
# VERDICT lines: none, one, three, crash. Before the change: one and three fail.
. "$HERE_LIB/lib_app.sh"
start_clean
say() { echo "$*" | tee -a "$OUT/result.txt"; }
FILES="/sdcard/Android/data/$PKG/files"
head -c 2000000 /dev/urandom > /tmp/t.bin
adb push /tmp/t.bin /data/local/tmp/t.bin >/dev/null
put() { adb shell "mkdir -p '$1' && cp /data/local/tmp/t.bin '$1/$2' && ls -l '$1/$2'" | tr -d '\r' | sed 's/^/INFO put: /'; }
# words: the page's words, read afresh (never a leftover from another screen); empty when the screen could not be read
words() {
    local i
    for i in 1 2 3 4 5; do
        rm -f /tmp/ui.xml; adb shell rm -f /sdcard/ui.xml
        adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
        [ -s /tmp/ui.xml ] && { grep -o 'text="[^"]*"' /tmp/ui.xml; return; }
        sleep 2
    done
}
space() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 10
    shot "$1"; words > "$OUT/$1.txt"
    grep -q "Inside the app" "$OUT/$1.txt" || say "VOID $1: the Space page was not read"
}

through_intro
settle 2
space none
grep -q "only inside the app" "$OUT/none.txt" && say "VERDICT FAIL none: a warning with nothing to warn about" || say "VERDICT PASS none: no takes, no line"

put "$FILES/FadCam/Camera/Back" "old take.mp4"
space one
grep -q "1 recording (.*) is kept only inside the app" "$OUT/one.txt" && say "VERDICT PASS one: one recording, its size, and what an uninstall does" || say "VERDICT FAIL one: no line"

put "$FILES/Joy Creator/Camera/Back" "new take.mp4"
put "$FILES/Joy Creator/Screen" "screen take.mp4"
put "$FILES/Joy Creator/Camera/Back" "temp_half.mp4"
put "$FILES/Joy Creator/Camera/Back" "notes.db"
space three
grep -q "3 recordings (.*) are kept only inside the app" "$OUT/three.txt" && say "VERDICT PASS three: both folders counted, half-made and other files not" || say "VERDICT FAIL three: $(grep -o '[0-9]* recordings* ([^)]*)' "$OUT/three.txt" | head -1)"
if adb logcat -d -b crash | grep -q "$PKG"; then say "VERDICT FAIL crash"; else say "VERDICT PASS no crash"; fi
