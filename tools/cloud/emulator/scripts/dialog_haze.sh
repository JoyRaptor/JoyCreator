# DLG-b (12-11): Joybot's resting heat shimmer in a pop-up. The bench (DialogBenchActivity, debug only) opens a
# yes/no, a delete and a notice; once he has landed, four shots 0.3 s apart (the strands waver between them) and a
# crop of the space under him, plus gfxinfo frame stats for a rough cost (an emulator, not the Note 9: the real cost
# check is the queued Note 9 run).
snap() { local f="$OUT/$1.png"; adb exec-out screencap -p > "$f"; echo "snap $f ($(stat -c %s "$f") bytes)"; [ -s "$f" ] || { rm -f "$f"; dead_device "snap $1"; }; }
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
for k in yes_no delete notice; do
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/com.fadcam.ui.dialogkit.DialogBenchActivity" --es kind "$k" --es side 0 >/dev/null
    settle 5
    adb shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1
    for i in 1 2 3 4; do snap "${k}_$i"; sleep 0.3; done
    settle 4
    echo "== $k gfxinfo"
    adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|99th percentile" | head -6
done
python3 - "$OUT" <<'PY'
# Where Joybot sits is found from the bench's own dump, so crop the shots around him for a close look.
import os, sys, subprocess
out = sys.argv[1]
try:
    from PIL import Image
except ImportError:
    print("no PIL: crops skipped"); sys.exit(0)
for name in sorted(os.listdir(out)):
    if not name.endswith(".png") or name.startswith("crop_"):
        continue
    im = Image.open(os.path.join(out, name))
    w, h = im.size
    # he sits in the lower part of the screen on an upright phone: keep the bottom 45%, full width
    im.crop((0, int(h * .55), w, h)).save(os.path.join(out, "crop_" + name))
print("crops done")
PY
echo "script done"
