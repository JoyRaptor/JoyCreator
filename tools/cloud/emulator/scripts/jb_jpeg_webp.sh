# W1-P028 (JBX-20): JoyBrush's Export menu writes a drawing as a JPEG and as a WebP, not only PNG. A stroke is drawn,
# then Joybot > Files > Export… > "Export as JPEG" and "Export as WebP" go through the system's save screen. The files
# are read back on the runner: the right kind by their first bytes (JPEG FF D8 FF, WebP RIFF....WEBP), decodable,
# a real size, and opaque (both flatten clear parts onto white; ffprobe's pixel format has no alpha).
# Starts JoyBrush directly as jb_leftovers.sh does. Prints CHECK lines and "JB_JPEG_WEBP: n passed, m failed".
. "$HERE_LIB/lib_app.sh"
CHECKS=0; FAILS=0
check() { CHECKS=$((CHECKS+1)); if [ "$2" = 1 ]; then echo "CHECK $1: PASS ${3:-}"; else FAILS=$((FAILS+1)); echo "CHECK $1: FAIL ${3:-}"; fi; }
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
if ! command -v ffprobe >/dev/null 2>&1; then
    sudo apt-get update -q >/dev/null 2>&1; sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
fi
adb shell pm enable com.android.documentsui >/dev/null 2>&1
adb shell 'find /sdcard/ -name "*.jpg" -o -name "*.webp" 2>/dev/null' > /tmp/had.txt
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
W=$(adb shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1/p' | tail -1); H=$(adb shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\2/p' | tail -1)
CX=$((W / 2)); CY=$((H / 2))
adb shell input swipe $((CX - 200)) "$CY" $((CX + 200)) $((CY + 100)) 700; settle 2
shot 00_stroke

open_export() {
    tap_text "Joybot"; settle 3
    tap_text "Files:" || tap_text "Files"; settle 2
    tap_text "Export…"; settle 3
}
open_export
listing export_menu 60
dump >/dev/null
for f in JPEG WebP; do
    python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Export as $f" | grep -qv '^0$' && check "the Export menu offers Export as $f" 1 || check "the Export menu offers Export as $f" 0
done

save_as() {   # <row text> <label>
    tap_text "$1"; settle 5
    shot "$2_picker"; listing "$2_picker" 30
    tap_text "=SAVE" || tap_text "=Save" || tap_text "SAVE"; settle 8
    shot "$2_saved"
}
save_as "Export as JPEG" jpeg
open_export
save_as "Export as WebP" webp
key 4; settle 2

adb shell 'find /sdcard/ -name "*.jpg" -o -name "*.webp" 2>/dev/null' > /tmp/now.txt
# the person's exports only: the app's own files (JoyBrush's thumbnails under Android/data) are not exports
# (run 48717735410 checked current.joybrush.hero.jpg instead of Board 1.jpg)
new=$(comm -13 <(sort /tmp/had.txt) <(sort /tmp/now.txt) | tr -d '\r' | grep -v '/Android/')
echo "new files:"; echo "$new"
for kind in jpg webp; do
    f=$(echo "$new" | grep -i "\.$kind$" | head -1)
    if [ -z "$f" ]; then check "a .$kind file was written" 0; continue; fi
    check "a .$kind file was written" 1 "($f)"
    adb pull "$f" "$OUT/export.$kind" >/dev/null
    head=$(od -A n -t x1 -N 12 "$OUT/export.$kind" | tr -d ' \n')
    if [ "$kind" = jpg ]; then ok=$([ "${head:0:6}" = ffd8ff ] && echo 1 || echo 0)
    else ok=$([ "${head:0:8}" = 52494646 ] && [ "${head:16:8}" = 57454250 ] && echo 1 || echo 0); fi
    check "the .$kind file really is that kind (first bytes)" "$ok" "($head)"
    info=$(ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,width,height,pix_fmt -of csv=p=0 "$OUT/export.$kind" 2>&1 | head -1)
    echo "ffprobe $kind: $info"
    w=$(echo "$info" | cut -d, -f2); h=$(echo "$info" | cut -d, -f3); pf=$(echo "$info" | cut -d, -f4)
    check "the .$kind file decodes to a real picture" "$([ "${w:-0}" -gt 100 ] 2>/dev/null && [ "${h:-0}" -gt 100 ] 2>/dev/null && echo 1 || echo 0)" "($info)"
    check "the .$kind file is opaque (clear parts flattened onto white)" "$(echo "$pf" | grep -qiE 'a$|rgba|argb|yuva' && echo 0 || echo 1)" "($pf)"
    adb shell rm -f "'$f'"
done
crash=$(adb logcat -d -b crash | grep -c "com.fadcam")
check "no crash" "$([ "$crash" -eq 0 ] && echo 1 || echo 0)"
echo "JB_JPEG_WEBP: $((CHECKS-FAILS)) passed, $FAILS failed"
echo "script done"
