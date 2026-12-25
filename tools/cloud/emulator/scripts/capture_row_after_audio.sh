# Capture opened on Audio (it remembers the last choice), then Camera and Screen: every button beside Record has its own place.
# Before 12-25 they all lay on the record button: a tap on Stop during a screen recording paused it. Emulator only.
. "$HERE_LIB/lib_app.sh"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
through_intro; settle 3
python3 - <<'PY'
import os, sys, time
sys.path.insert(0, "tools/cloud/emulator")
import jbout as j
def open_():
    j.sh("am force-stop " + j.PKG); time.sleep(1)
    j.sh("am start -n %s/com.fadcam.MainActivity --ei navigate_to_tab 0" % j.PKG); time.sleep(9)
    for w in ("Got it", "Not now"):
        n = j.find(w, None, True)
        if n: j.tap_xy(n.cx, n.cy); time.sleep(1)
def choose(w):
    n = j.find(w, None, True); j.check(n is not None, "'%s' is there" % w)
    if n: j.tap_xy(n.cx, n.cy); time.sleep(4)
def apart(where, names):
    ns = j.ui(); got = {w: j.find(w, ns, True) for w in names}; j.shot(where)
    j.check(all(got.values()), "%s: all there: %s" % (where, {w: n.b if n else None for w, n in got.items()}))
    seen = [(w, n) for w, n in got.items() if n]
    for i, (a, m) in enumerate(seen):
        for b, n in seen[i + 1:]:
            over = min(m.b[2], n.b[2]) - max(m.b[0], n.b[0]) > 4 and min(m.b[3], n.b[3]) - max(m.b[1], n.b[1]) > 4
            j.check(not over, "%s: '%s' and '%s' do not lie on each other" % (where, a, b))
CAM = ["Start recording", "Take a photo", "Torch", "Switch camera"]
open_(); apart("camera_first", CAM)
choose("Record sound only"); open_()
choose("Record with the camera"); apart("camera_after_audio", CAM)
choose("Record sound only"); open_()
choose("Record the screen")
j.sh("appops set %s PROJECT_MEDIA allow" % j.PKG)
rec = j.find("Start recording", None, True); j.tap_xy(rec.cx, rec.cy); time.sleep(4)
for w in ("Start now", "Start"):
    n = j.find(w, None, True)
    if n and "MediaProjection" in j.sh("dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'"): j.tap_xy(n.cx, n.cy); time.sleep(5); break
apart("screen_recording", ["Stop recording", "Pause"])
j.tap_xy(rec.cx, rec.cy); time.sleep(7)
j.check("ScreenRecordingService" not in j.sh("dumpsys activity services " + j.PKG), "a tap on the middle button ends the screen recording")
j.shot("screen_ended"); j.crashes("end")
j.sh("appops set %s PROJECT_MEDIA default" % j.PKG)
sys.exit(1 if j.counts["FAIL"] else 0)
PY
