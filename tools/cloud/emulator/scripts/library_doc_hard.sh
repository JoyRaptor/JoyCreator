# DOC-1 (12-24): documents that are not tidy, opened from the Library and read as a page: broken marks, broken and wide tables,
# pictures that are not there, a book of 280 chapters, a 1.9 MB script with no empty line, 60 photos, an old Windows file.
. "$HERE_LIB/lib_app.sh"
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
python3 "$HERE_LIB/messy_docs.py" /tmp/docs || exit 1
adb push /tmp/docs/. "$F/" >/dev/null
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
check() { if [ "$1" = 0 ]; then echo "CHECK $2: PASS"; else echo "CHECK $2: FAIL"; fi; }
ANR0=0
well() {   # <what>: no crash, not frozen, still the same app
    local n; n=$(adb logcat -d -b crash | grep -c "FATAL EXCEPTION"); [ "$n" = 0 ]; check $? "$1: no crash"
    n=$(adb logcat -d -b events | grep -c "am_anr"); [ "$n" -le "$ANR0" ]; check $? "$1: never stops answering"; ANR0=$n
}
open_doc() {   # <name>: the editor, however it was left (Read is remembered)
    adb logcat -c; ANR0=0
    adb shell am start -n "$DOOR" -e room library --ez all true -e q "$1" --ez sheet true >/dev/null; settle 12
    local xy; xy=$(adb logcat -d -s LibraryDoor:I | grep -o "row Open at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //')
    [ -n "$xy" ] || { echo "CHECK $1 opens: FAIL"; return; }
    adb shell input tap ${xy%,*} ${xy#*,}; settle "${2:-8}"
}
shown() { adb logcat -d -s DocRead:I | tr -d '\r' | grep "shown look" | tail -1; }
swipes() { local i; for i in $(seq 1 "$1"); do adb shell input swipe $((W / 2)) $((H * 4 / 5)) $((W / 2)) $((H / 5)) 120; done; settle 3; }

open_doc zzmessy
tap_text "Read it as a page" >/dev/null 2>&1; settle 5
echo "messy: $(shown)"; shot messy_1; swipes 1; shot messy_2; swipes 1; shot messy_3; well messy
key 4; settle 3

open_doc zzbook 10
echo "book: $(shown)"; shot book_1; swipes 6; shot book_2
MS=$(shown | grep -o "ms=[0-9]*" | tr -dc 0-9); [ -n "$MS" ] && [ "$MS" -lt 3000 ]; check $? "a book of 280 chapters is laid out in ${MS:-?} ms"
well book; key 4; settle 3

open_doc zzscript 30
echo "script: $(shown)"; shot script_1; swipes 6; shot script_2; well "a 1.9 MB script"
key 4; settle 5

open_doc zzalbum 25
echo "album: $(shown)"; adb shell dumpsys meminfo "$PKG" | grep -E "Native Heap|TOTAL PSS|Graphics:" | head -4
shot album_1; swipes 40; shot album_2; well "sixty photos"
adb logcat -d -s DocPictures:* | grep -c "not found" | sed 's/^/pictures not found: /'
key 4; settle 3

SUM0=$(adb shell md5sum "$F/zzold.txt" | cut -d' ' -f1)
open_doc zzold
shot old_read; tap_text "Edit the words" >/dev/null 2>&1; settle 3; shot old_edit
adb shell input tap $((W / 2)) $((H * 3 / 5)); settle 2; adb shell input keyevent 123; adb shell input text "more"; settle 3
key 4; settle 1; key 4; settle 5
adb exec-out cat "$F/zzold.txt" > "$OUT/old_after.txt"
python3 - "$OUT/old_after.txt" <<'PY'
import sys
b = open(sys.argv[1], "rb").read()
t = b.decode("windows-1252", "replace")
ok = t.startswith("Caf\u00e9 \u201cna\u00efve\u201d \u2014 \u20ac5\r\n") and "more" in t and b"\xef\xbf\xbd" not in b
print("CHECK an old Windows file edited here keeps its letters: %s %r" % ("PASS" if ok else "FAIL", b[:60]))
PY
well "an old file"
echo "script done"
