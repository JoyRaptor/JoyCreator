# A paused film must show the SAME frame after a title is added, undone and redone (Note 9, 12-22: each step moved it on by one).
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
proj TEST-frame '{"clips":[c("wide",4000)]}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
open_studio TEST-frame; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done
settle 4; shot f_open
for i in 1 2 3 4; do has tool_text_icon && break; swipe 918 2120 300 2120 300; settle 2; done
tap_text tool_text_icon >/dev/null 2>&1; settle 5; key 4; settle 2; tap 1033 38; settle 30   # the looks' pictures may still be drawn on an old build
shot f_added
for k in 1 2 3; do
    tap_text btn_undo >/dev/null 2>&1; settle 12; shot f_undo_$k
    tap_text btn_redo >/dev/null 2>&1; settle 12; shot f_redo_$k
done
adb logcat -d -s FxLivePreview:* | cut -c1-120
gave=$(adb logcat -d -s FxLivePreview:* | grep -c "live FX preview released"); [ "$gave" = 0 ] && echo "PASS the film stays in one place through Undo and Redo" || echo "FAIL the film changed place $gave times"
adb logcat -d -s UndoManager:* | grep -cE 'Undone|Redone' | sed 's/^/steps that ran: /'
pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
python3 - "$OUT" <<'PY' | tee /tmp/frame.txt
# the film's own burned-in clock, top left of the picture: the same frame = the same pixels there
import glob, sys
from PIL import Image, ImageChops
def film(im):
    w, h = im.size; px = im.load()
    for y in range(int(h * .08), int(h * .6)):          # first row where the first bar is solid red
        if all(px[x, y][0] > 200 and px[x, y][1] < 60 and px[x, y][2] < 60 for x in (int(w * .10), int(w * .13))): return y
    return -1
first = None
for f in sorted(glob.glob(sys.argv[1] + "/*_f_*.png")):
    im = Image.open(f).convert("RGB"); y = film(im); w = im.size[0]
    c = im.crop((0, y, int(w * .22), y + int(w * .07)))
    if first is None: first = c
    d = sum(1 for p in ImageChops.difference(first, c).getdata() if max(p) > 90)
    print(("same" if d < 12 else "MOVED"), f.split("/")[-1], "film top", y, "pixels differing", d)
PY
n=$(grep -c MOVED /tmp/frame.txt); m=$(grep -c "^same" /tmp/frame.txt)
[ "$n" = 0 ] && [ "$m" -ge 8 ] && r=1 || r=0; yes_no "the paused film keeps its frame through a title's add, Undo and Redo ($n of 8 moved)" $r
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
