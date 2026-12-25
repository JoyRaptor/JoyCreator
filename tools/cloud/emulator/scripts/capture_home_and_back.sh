# A camera recording, Home, and back: is the camera's picture there again, during the take and after it? Emulator only.
. "$HERE_LIB/lib_app.sh"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
python3 -c "import PIL" 2>/dev/null || python3 -m pip install -q pillow >/dev/null 2>&1 || true
through_intro; settle 3
python3 - <<'PY'
import sys, time
sys.path.insert(0, "tools/cloud/emulator")
import jbout as j
from PIL import Image, ImageStat
def light(name):
    im = Image.open(j.shot(name)).convert("L"); w, h = im.size
    s = ImageStat.Stat(im.crop((int(w * .25), int(h * .25), int(w * .75), int(h * .6))))
    return s.mean[0]
def there(name, tries=5):
    for _ in range(tries):
        v = light(name)
        if v > 40: break
        time.sleep(3)
    j.check(v > 40, "%s: the camera's picture shows (brightness %.0f)" % (name, v)); return v
def back_in(): j.sh("am start -n %s/com.fadcam.MainActivity" % j.PKG); time.sleep(5)
j.sh("am force-stop " + j.PKG); j.sh("am start -n %s/com.fadcam.MainActivity --ei navigate_to_tab 0" % j.PKG); time.sleep(10)
for w in ("Got it", "Not now"):
    n = j.find(w, None, True)
    if n: j.tap_xy(n.cx, n.cy); time.sleep(1)
n = j.find("Record with the camera", None, True)
if n: j.tap_xy(n.cx, n.cy); time.sleep(4)
there("before")
rec = j.find("Start recording", None, True)
j.key("KEYCODE_HOME"); time.sleep(4); back_in(); there("idle_back")
j.tap_xy(rec.cx, rec.cy); time.sleep(9); there("take")
j.key("KEYCODE_HOME"); time.sleep(5); back_in(); there("take_back")
j.tap_xy(rec.cx, rec.cy); time.sleep(9); there("after_take")
j.sh("logcat -d | grep -E 'RecordingService|CaptureF|GLRecordingPipeline|CameraTake|TakeFilm|GLWatermark' | tail -400 > /sdcard/rec.txt"); j.adb("pull", "/sdcard/rec.txt", j.OUT + "/recorder.txt")
j.crashes("end")
sys.exit(1 if j.counts["FAIL"] else 0)
PY
