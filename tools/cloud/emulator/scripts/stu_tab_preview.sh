# STU-TAB-PREVIEW (tablet 12-10): Studio sideways on a tablet opened the template slideshow with NO picture: the
# "Opening project" cover sat inside the editor column (taking the picture's whole height) and never dropped, because
# the first clip is a picture the video player cannot read. Makes the Slideshow template project, then opens it cold
# sideways and upright. Pass: the picture (player_container) has real height above the grab bar, and the cover is gone.
. "$HERE_LIB/lib_app.sh"

top() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
newest() { adb shell run-as "$PKG" ls -t files/faditor/projects 2>/dev/null | tr -d '\r' | head -1; }
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 5; }
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}

check_picture() {
    dump "$1"
    python3 - /tmp/ui.xml "$1" <<'PY' | tee -a "$OUT/result.txt"
import re, sys, xml.etree.ElementTree as ET
tag = sys.argv[2]
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print("FAIL %s: no screen dump" % tag); sys.exit(0)
b = {}
for n in root.iter("node"):
    rid = n.get("resource-id", "").split("/")[-1]
    if rid in ("player_container", "timeline_grab_bar", "controls_section", "remux_progress_overlay", "image_preview"):
        b.setdefault(rid, list(map(int, re.findall(r"[0-9]+", n.get("bounds")))))
for k, v in sorted(b.items()):
    print("INFO %s %s %s" % (tag, k, v))
pc, gb = b.get("player_container"), b.get("timeline_grab_bar")
h = pc[3] - pc[1] if pc else 0
ok = pc is not None and h >= 200 and (gb is None or pc[1] < gb[1])
print(("PASS" if ok else "FAIL") + " %s: picture %d px tall%s" % (tag, h, "" if gb is None else ", grab bar at y=%d" % gb[1]))
print(("FAIL" if "remux_progress_overlay" in b else "PASS") + " %s: the opening cover is %s" % (
    tag, "still up" if "remux_progress_overlay" in b else "gone"))
PY
    adb logcat -d -s PreviewPip:I > "$OUT/pip_$1.txt"
    adb logcat -d | grep -E "FaditorPlayerManager: Player error|UnrecognizedInputFormat" | head -3 > "$OUT/player_errors_$1.txt"
}

through_intro
settle 4
rot 0
tap_text "Start one" >/dev/null 2>&1 || tap_text "=New" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
wait_for "Start from a template" 15 || echo "no template row on the Start sheet" | tee -a "$OUT/result.txt"
tap_text "Start from a template" >/dev/null; settle 4
wait_for "=Slideshow" 20 || echo "no Slideshow card" | tee -a "$OUT/result.txt"
tap_text "=Slideshow" >/dev/null; settle 4
for i in 1 2 3 4; do
    dump
    python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Make my project" | grep -qv '^0$' && break
    swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H * 2 / 5)) 400; settle 2
done
tap_text "Make my project" >/dev/null || echo "FAIL no Make my project button" | tee -a "$OUT/result.txt"
settle 12
shot made_upright
check_picture made_upright
ID=$(newest)
echo "INFO project $ID" | tee -a "$OUT/result.txt"

# cold, sideways (the tablet's case)
adb shell am force-stop "$PKG"; settle 2
rot 1
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$ID" >/dev/null
settle 15
tap_text "Got it" >/dev/null 2>&1 && settle 2
shot sideways_cold
check_picture sideways_cold

# cold, upright
adb shell am force-stop "$PKG"; settle 2
rot 0
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.faditor.FaditorEditorActivity" --es faditor_project_id "$ID" >/dev/null
settle 15
tap_text "Got it" >/dev/null 2>&1 && settle 2
shot upright_cold
check_picture upright_cold

# turned while open
rot 1; settle 4
shot turned_open
check_picture turned_open
rot 0
adb logcat -d | grep -E "FATAL EXCEPTION|ANR in" | head -5 | sed 's/^/LOG /' | tee -a "$OUT/result.txt"
echo "script done"
