# Edge hunt 12-22: the lobby, Library, Settings, Space, Recently deleted, Backup, the folder step and the player at
#   big    the Note 9's size with Android's text at 1.5
#   tiny   a 320 x 568 dp phone (640x1136 @320) with text at 1.3
#   wide   a 1280 x 600 dp window (2560x1200 @320)
# A shot of each (judge by eye) and controls.txt: every tappable thing with no words and no label, or under 24 dp a side.
# Emulator only; sizes and text scale are put back on exit. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
FOLDER=/sdcard/Documents/JoyCreatorTest
REP="$OUT/controls.txt"; : > "$REP"
back_to_normal() { adb shell wm size 1080x2220; adb shell wm density 315; adb shell settings put system font_scale 1.0; }
trap back_to_normal EXIT
crashes() { adb logcat -d -b crash | grep -c "FATAL EXCEPTION"; }

scan() { # scan <name> <density>: unlabelled and tiny controls
    python3 - "$HERE_LIB" "$1" "$2" <<'PY' >> "$REP"
import sys, xml.etree.ElementTree as ET, re
_, _, name, dens = sys.argv
try: root = ET.parse("/tmp/ui.xml").getroot()
except Exception as e: print(name, "NO DUMP", e); sys.exit()
def words(n):
    return " ".join(x for m in n.iter("node") for x in (m.get("text", ""), m.get("content-desc", "")) if x).strip()
for n in root.iter("node"):
    if n.get("clickable") != "true" or "joycreator" not in n.get("package", "") and "fadcam" not in n.get("package", ""): continue
    x0, y0, x1, y1 = map(int, re.findall(r"-?\d+", n.get("bounds")))
    w, h = (x1 - x0) * 160 / int(dens), (y1 - y0) * 160 / int(dens)
    if w <= 0 or h <= 0: continue
    t = words(n)
    why = []
    if not t: why.append("NO LABEL")
    if min(w, h) < 24: why.append("TINY %dx%d dp" % (w, h))
    if why: print(name, "|", ", ".join(why), "|", t[:50], "|", n.get("resource-id", "").split("/")[-1], n.get("class", "").split(".")[-1], (x0, y0, x1, y1))
PY
}
see() { shot "$1"; dump "$1"; scan "$1" "$DENS"; }
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle 6; }

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
# something to look at: two videos (one with a long name), a picture, a note
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=640x360:rate=30:duration=8" -f lavfi -i "sine=frequency=440:duration=8" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest /tmp/e.mp4
make_test_png /tmp/e.png
adb shell mkdir -p "$FOLDER/Clips" "$FOLDER/Pictures"
adb push /tmp/e.mp4 "$FOLDER/Clips/TEST clip.mp4" >/dev/null
adb push /tmp/e.mp4 "$FOLDER/Clips/TEST a very long name for a video that somebody typed while holding a baby on the train home.mp4" >/dev/null
adb push /tmp/e.png "$FOLDER/Pictures/TEST picture.png" >/dev/null
adb shell "echo 'hello' > '$FOLDER/TEST note.md'"

# placed <walk step> <view id> <container id> <bottom|inside>: is the view where it belongs?
placed() {
    python3 - "$OUT/ui_$1.xml" "$@" <<'PY'
import re, sys, xml.etree.ElementTree as E
path, step, view, box, how = sys.argv[1:6]
at = {}
for n in E.parse(path).getroot().iter("node"):
    at.setdefault(n.get("resource-id", "").split("/")[-1], [int(x) for x in re.findall(r"-?\d+", n.get("bounds"))])
v, b = at.get(view), at.get(box)
if not v or not b: print("FAIL %s: %s is not on the screen" % (step, view)); sys.exit()
if how == "bottom": ok, words = b[3] - v[3] <= 8, "ends at %d, the screen at %d" % (v[3], b[3])
else: ok, words = v[2] <= b[2] and v[2] - v[0] >= 0.9 * (v[3] - v[1]), "spans %s of %s" % (v, b)
print("%s %s: %s %s" % ("PASS" if ok else "FAIL", step, view, words))
PY
}

for size in big tiny wide; do
    adb shell am force-stop "$PKG"
    case $size in
        big)  adb shell wm size 1080x2220; DENS=315; F=1.5 ;;
        tiny) adb shell wm size 640x1136;  DENS=320; F=1.3 ;;
        wide) adb shell wm size 2560x1200; DENS=320; F=1.0 ;;
    esac
    adb shell wm density $DENS; adb shell settings put system font_scale $F; settle 6
    launch_app; settle 10
    tap_text "=Got it" >/dev/null 2>&1; settle 1
    see "${size}_lobby"
    tap_text "Search" >/dev/null 2>&1; settle 3; see "${size}_palette"; key 4; settle 1; key 4; settle 1
    launch_app; settle 4
    tap_text "=Start one" >/dev/null 2>&1 || tap_text "=New" >/dev/null 2>&1; settle 3; see "${size}_start_one"; key 4; settle 2
    overlay library; tap_text "=All" >/dev/null 2>&1; settle 2; see "${size}_library"
    placed "${size}_library" library_dock content bottom; placed "${size}_library" library_select content inside
    W=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+$'); X=${W%x*}; Y=${W#*x}
    hold_text "TEST clip" 1200; settle 3; see "${size}_library_sheet"
    swipe $((X / 2)) $((Y * 8 / 10)) $((X / 2)) $((Y * 3 / 10)) 300; settle 2; see "${size}_library_sheet_down"
    key 4; settle 2
    overlay library; tap_text "=All" >/dev/null 2>&1; settle 2; tap_text "TEST clip" >/dev/null 2>&1; settle 6; tap $((X / 2)) $((Y / 3)); settle 1; see "${size}_player"; key 4; settle 2
    overlay trash; see "${size}_trash"; key 4; settle 1
    overlay settings; see "${size}_settings"; placed "${size}_settings" settingshub_dock content bottom
    for k in 1 2 3 4; do swipe $((X / 2)) $((Y * 6 / 10)) $((X / 2)) $((Y * 2 / 10)) 400; settle 2; see "${size}_settings_$k"; done
    adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 6; see "${size}_space"; key 4; settle 1
    adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.BackupActivity" >/dev/null; settle 5; see "${size}_backup"
    swipe $((X / 2)) $((Y * 8 / 10)) $((X / 2)) $((Y * 2 / 10)) 400; settle 2; see "${size}_backup_down"
    if grep -q 'text="Close"' "$OUT/ui_${size}_backup_down.xml"; then echo "PASS $size backup: Close can be reached"; else echo "FAIL $size backup: Close cannot be reached"; fi; key 4; settle 1
    adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.JoyFolderSetupActivity" >/dev/null; settle 5; see "${size}_folder"
    swipe $((X / 2)) $((Y * 8 / 10)) $((X / 2)) $((Y * 2 / 10)) 400; settle 2; see "${size}_folder_down"; key 4; settle 1
    echo "crashes after $size: $(crashes)"
done

# the intro at big text and on the tiny screen (a new install each time: this wipes the app, emulator only)
for size in big tiny; do
    case $size in big) adb shell wm size 1080x2220; DENS=315; F=1.5 ;; tiny) adb shell wm size 640x1136; DENS=320; F=1.3 ;; esac
    adb shell wm density $DENS; adb shell settings put system font_scale $F
    adb shell pm clear "$PKG" >/dev/null; settle 4; launch_app; settle 9; see "${size}_intro_1"
    tap_text "Start creating" >/dev/null 2>&1; settle 4; see "${size}_intro_2"
    tap_text "Let me in" >/dev/null 2>&1 || tap_text "Continue" >/dev/null 2>&1; settle 5; see "${size}_intro_folder"
done
adb logcat -d -b crash > "$OUT/crash-buffer.txt"
echo "crashes: $(crashes)"
sort -u "$REP" | head -120
echo "script done"
