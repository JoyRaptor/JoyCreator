# CAP-leaveclose: Capture is left while a film is still being closed (today's app, the recorder people use). Is the film whole when the
# app lives on, and what is left of it when Android ends the app meanwhile? Nothing in the app is changed: the debug probe
# (FieldTakeProbe, slow-storage) makes the take's own file line wait, as a slow card would. Emulator only; its films go with it.
# limit: 2400
. "$HERE_LIB/lib_app.sh"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
which ffprobe >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
adb logcat -G 16M
through_intro; settle 3
python3 - <<'PY'
import re, subprocess, sys, time
sys.path.insert(0, "tools/cloud/emulator")
import jbout as j
FILES = "/sdcard/Android/data/%s/files" % j.PKG
def log(): return j.sh("logcat -d", 60)
def door(step, *a): j.sh("am start -n %s/com.fadcam.ui.RoomDoorActivity -e room field-take --es do %s %s" % (j.PKG, step, " ".join(a)))
def pid(): return j.sh("pidof " + j.PKG).strip()
def adj():
    p = pid()
    return j.sh("cat /proc/%s/oom_score_adj" % p).strip() if p else "no process"
def service(): return "RecordingService" in j.sh("dumpsys activity services " + j.PKG)
def wait(words, secs, since=0):
    end = time.time() + secs
    while time.time() < end:
        if re.search(words, log()): return True
        time.sleep(1)
    return False
def capture():
    j.sh("am start -n %s/com.fadcam.MainActivity --ei navigate_to_tab 0" % j.PKG); time.sleep(8)
    for w in ("Got it", "Not now"):
        n = j.find(w, None, True)
        if n: j.tap_xy(n.cx, n.cy); time.sleep(1)
    n = j.find("Record with the camera", None, True)
    if n: j.tap_xy(n.cx, n.cy); time.sleep(4)
    return j.find("Start recording", None, True)
def films(): return [f for f in j.sh("find %s -name '*.mp4' -newer %s/TEST_mark" % (FILES, FILES)).split("\n") if f.endswith(".mp4")]
def inside(f):
    j.adb("pull", f, "/tmp/film.mp4", timeout=120)
    out = {}
    for k in "va":
        r = subprocess.run(["ffprobe", "-v", "error", "-select_streams", k + ":0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", "/tmp/film.mp4"], capture_output=True, text=True).stdout
        t = [float(x) for x in re.findall(r"^-?[0-9.]+", r, re.M)]
        out[k] = (len(t), max(t) if t else 0.0)
    bad = subprocess.run(["ffmpeg", "-v", "error", "-i", "/tmp/film.mp4", "-f", "null", "-"], capture_output=True, text=True).stderr
    return out, len([l for l in bad.split("\n") if l and "non monoton" not in l and "Last message" not in l])
def case(name, *a, **k):
    for go in range(3):         # the emulator's own camera sometimes gives no picture for ten seconds and then fails
        if filmed(name, *a, **k): return
        j.say("INFO", "%s: the take did not begin, try %d of 3; nothing was tried in it" % (name, go + 1))
    j.check(False, name + ": no take began, this case shows nothing")
def filmed(name, secs, ms=0, after=None, leave=True, kill=False, rest=60, dark=False):
    print("######## " + name, flush=True)
    j.sh("am force-stop " + j.PKG); time.sleep(2)
    j.sh("mkdir -p %s; touch %s/TEST_mark" % (FILES, FILES)); time.sleep(1); j.sh("logcat -c")
    capture()
    for go in range(2):         # a slow emulator may take half a minute to open the probe's door
        door("slow-storage", "--ei ms %d" % max(ms, 1), "" if after is None else "--ei after_ms %d" % after)
        if wait("field: ok slow-storage", 40): break
    else: return False
    time.sleep(1)
    rec = capture()
    if not rec: return False
    j.tap_xy(rec.cx, rec.cy)
    if not wait("first picture drawn into the film", 40): return False
    time.sleep(secs)
    if "stopRecording sequence initiated" in log(): return False        # it ended by itself: a press now would begin another one
    j.tap_xy(rec.cx, rec.cy)
    if not j.check(wait("stopRecording sequence initiated", 15), name + ": the take was stopped"): return True
    time.sleep(2); before = adj()
    if leave: j.key("KEYCODE_SLEEP" if dark else "KEYCODE_HOME"); time.sleep(3)
    j.say("INFO", "%s: Android's number for the app, Capture on screen %s, %s later %s (900 and more: first to go); recorder's service there: %s"
          % (name, before, "dark" if dark else "left" if leave else "still there,", adj(), service()))
    if dark:
        closing = "Muxer released and file closed" not in log()
        awake = "FadCam:RecordingService" in j.sh("dumpsys power")
        j.check(closing, name + ": the film is still being closed when the phone is asked whether it is kept awake")
        j.check(awake, name + ": the phone is kept awake while the film closes")
    drained = wait("FINAL RECORDING STATS", 40)
    time.sleep(2); l = log()
    m = re.findall(r"Video: (\d+) samples, last pts=([0-9.]+)s", l); a = re.findall(r"Audio: (\d+) samples, last pts=([0-9.]+)s", l)
    want = (int(m[-1][0]), float(m[-1][1]), int(a[-1][0]) if a else 0, float(a[-1][1]) if a else 0.0) if m else (0, 0.0, 0, 0.0)
    if not drained: j.say("INFO", name + ": the recorder did not say what it had given")
    if kill:
        was = pid(); still = "Muxer released and file closed" not in l
        j.say("INFO", "%s: still closing when the app is ended: %s" % (name, still))
        j.sh("am kill " + j.PKG); time.sleep(3); now = pid()
        j.say("INFO", "%s: Android's own ending of apps out of sight (am kill): %s" % (name, "the app is gone" if now != was else "it is let alone"))
        if now == was: time.sleep(rest)
    else:
        time.sleep(rest); l = log()
        j.say("INFO", "%s: after the wait the file is closed: %s; given up waiting for the storage: %s; service there: %s" % (name, "Muxer released and file closed" in l, "did not finish the file in time" in l, service()))
    f = films()
    for one in f:
        size = j.sh("stat -c %%s '%s'" % one).strip(); got, bad = inside(one)
        j.say("INFO", "%s: on the card %s bytes: pictures %d of %d, to %.2f of %.2f s; sound %d of %d, to %.2f of %.2f s; complaints when played %d"
              % (name, size, got["v"][0], want[0], got["v"][1], want[1], got["a"][0], want[2], got["a"][1], want[3], bad))
        j.check(got["v"][0] >= want[0] > 0, "%s: every picture is in the film (missing at the end: %.2f s)" % (name, want[1] - got["v"][1]))
    if not f: j.check(False, name + ": there is no film on the card")
    j.sh("logcat -d > /sdcard/l.txt"); j.adb("pull", "/sdcard/l.txt", "%s/log_%s.txt" % (j.OUT, re.sub("[^a-z0-9]+", "_", name.lower())), timeout=120)
    if dark: j.key("KEYCODE_WAKEUP"); j.sh("wm dismiss-keyguard"); time.sleep(2)
    if kill:
        j.sh("logcat -c"); capture(); time.sleep(6)
        told = "record_cut_short" in log() or "RecorderSays" in log()
        j.shot(name + "_opened_again")
        words = re.findall(r"android\.bigText=\w+ \((.*)\)", j.sh("dumpsys notification --noredact", 60))
        j.say("INFO", "%s: opened again: the person is told: %s %s" % (name, told, words))
        j.check(len(films()) > 0, name + ": the film is still there after the next start")
    return True
time.sleep(1)
capture(); door("begin", "--es what plain", "--es recorder old"); time.sleep(4)
j.say("INFO", "the probe: " + " / ".join(re.findall(r"field: (.*)", log())[-3:]))
case("plain, stay", 12, leave=False, rest=15)
case("plain, leave", 12, rest=15)
case("slow 20 s, leave, lives on", 12, ms=20000, rest=40)
case("slow 45 s, leave, lives on", 12, ms=45000, rest=75)
case("slow, leave, ended", 12, ms=20000, kill=True)
case("slow, leave, ended, 3 s take", 3, ms=20000, kill=True)
case("storage stands from the first moment, leave, ended", 12, ms=60000, after=0, kill=True)
case("storage stands from 14 s on, leave, ended", 24, ms=60000, after=14000, kill=True)
case("slow 20 s, screen dark, lives on", 12, ms=20000, rest=40, dark=True)
case("slow, screen dark, ended, 3 s take", 3, ms=20000, kill=True, dark=True)
j.crashes("end")
sys.exit(1 if j.counts["FAIL"] else 0)
PY
