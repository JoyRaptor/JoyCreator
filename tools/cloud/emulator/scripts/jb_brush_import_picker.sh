# BIM-i: brush import through the REAL system file picker. Seeded files in the Joy folder's parent are picked one by one
# from JoyBrush's brush drawer ("Import..."): a good MyPaint brush (comes in), the same one again (not added twice,
# BIM-d), a Photoshop file that is junk (refused in words), a picture (refused), and a 33 MB file (too big, BIM-b/c).
# Each pick is judged by the files that appear in Supplies/Brushes, by the app's own import log (tag JoyBrushImport) and by
# the words on the screen I look at afterwards. Nothing here needs a real Photoshop or Procreate file: those are covered by
# the JVM tests that hold real files; this proves the picker path and the plain words on a phone.
. "$HERE_LIB/lib_app.sh"
result() { echo "$1" | tee -a "$OUT/result.txt"; }
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
cat > /tmp/Soft_charcoal.myb <<'J'
{"version": 3, "comment": "", "group": "", "parent_brush_name": "",
 "settings": {"radius_logarithmic": {"base_value": 1.5, "inputs": {}}}}
J
printf '\000\006\000\002\001' > /tmp/Broken.abr
python3 - <<'PY'
import zlib, struct
def chunk(t, d):
    c = struct.pack('>I', len(d)) + t + d
    return c + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
raw = b''.join(b'\x00' + bytes([200, 100, 50]) * 8 for _ in range(8))
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 8, 8, 8, 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b'')
open('/tmp/holiday.png', 'wb').write(png)
PY
D=/sdcard/Download   # this emulator's picker lists only Recent, Images and Downloads
adb push /tmp/Soft_charcoal.myb "$D/Soft charcoal.myb" >/dev/null
adb push /tmp/Broken.abr "$D/Broken.abr" >/dev/null
adb push /tmp/holiday.png "$D/holiday.png" >/dev/null
adb shell "dd if=/dev/zero of=$D/Huge.abr bs=1048576 count=33 2>/dev/null"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1; settle 10
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"; settle 2
adb logcat -c
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 12
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
shot 00_canvas

brushes() { adb shell "ls '$F/Supplies/Brushes' 2>/dev/null" | tr -d '\r' | grep -c 'brush.json' ; }

# pick NAME LABEL: open the drawer, press Import..., find NAME in the system picker, tap it, and look at the words.
pick() {
    local name="$1" tag="$2"
    tap_text "tap again for the brushes" >/dev/null 2>&1; settle 3
    tap_text "=Import…" >/dev/null 2>&1 || tap_text "Import…" >/dev/null 2>&1 || { result "FAIL $tag: no Import button in the brush drawer"; shot "${tag}_no_import"; return 1; }
    settle 6; shot "${tag}_picker"; dump "${tag}_picker"
    if ! tap_text "=$name" >/dev/null 2>&1; then
        tap_text "Show roots" >/dev/null 2>&1; settle 2; shot "${tag}_roots"
        tap_text "=Downloads" >/dev/null 2>&1; settle 3
        shot "${tag}_picker_folder"
        tap_text "=$name" >/dev/null 2>&1 || tap_text "$name" >/dev/null 2>&1 || { result "FAIL $tag: $name not found in the picker"; shot "${tag}_not_found"; adb shell input keyevent 4; settle 2; return 1; }
    fi
    settle 1; shot "${tag}_words_0"; settle 3; shot "${tag}_words_1"
    dump "${tag}_after"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i "brush\|added\|could\|too big\|already" | head -8
    return 0
}

B0=$(brushes); result "brushes at start: $B0"
pick "Soft charcoal.myb" 10_good || exit_early=1
B1=$(brushes); result "after the good file: $B1"
[ "$B1" -eq $((B0 + 1)) ] && result "PASS good: one brush file written" || result "FAIL good: expected $((B0 + 1)), saw $B1"

pick "Soft charcoal.myb" 20_again || result "FAIL repeat: could not pick"
B2=$(brushes); result "after the same file again: $B2"
[ "$B2" -eq "$B1" ] && [ "$B1" -gt "$B0" ] && result "PASS repeat: not added twice" || result "FAIL repeat: duplicate written or first import missing ($B1 -> $B2)"

pick "Broken.abr" 30_junk_abr && [ "$(brushes)" -eq "$B2" ] && result "PASS junk .abr: nothing written" || result "FAIL junk .abr: not picked or something was written"

pick "holiday.png" 40_picture && [ "$(brushes)" -eq "$B2" ] && result "PASS picture: nothing written" || result "FAIL picture: not picked or something was written"

pick "Huge.abr" 50_huge && [ "$(brushes)" -eq "$B2" ] && result "PASS 33 MB file: nothing written" || result "FAIL 33 MB file: not picked or something was written"

echo "== the app's import log"; adb logcat -d -s JoyBrushImport:I | tail -20 | tee "$OUT/import_log.txt"
if adb logcat -d -s AndroidRuntime:E | grep -q "FATAL"; then result "FAIL: the app crashed"; else result "PASS: no crash"; fi
adb shell "rm -f '$D/Huge.abr'"
echo "script done"
