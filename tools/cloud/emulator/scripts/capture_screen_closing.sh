# CAP-screenslowclose: a take of the screen is stopped and the app left while the storage still writes the film's last pieces. The
# recorder waits half a minute for it and then lets go of its service. What is left of the film when Android ends the app before and
# after that? Nothing in the app is changed: the debug probe (FieldTakeProbe, slow-screen) makes the take's own file line wait, as a
# slow card would. Emulator only; its films go with it.
# limit: 2400
. "$HERE_LIB/lib_app.sh"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1; done
adb shell appops set "$PKG" PROJECT_MEDIA allow
which ffprobe >/dev/null || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
adb logcat -G 16M
through_intro; settle 3
python3 - <<'PY'
import re, subprocess, sys, time
sys.path.insert(0, "tools/cloud/emulator")
import jbout as j
FILES = "/sdcard/Android/data/%s/files" % j.PKG
def log(): return j.sh("logcat -d -s FieldTake:*", 60)
def wait(words, secs):
    end = time.time() + secs
    while time.time() < end:
        if re.search(words, log()): return True
        time.sleep(0.5)
    return False
def step(what, *a, secs=60):
    had = len(re.findall("field: ok " + what, log()))
    j.sh("am start -n %s/com.fadcam.ui.RoomDoorActivity -e room field-take --es do %s %s" % (j.PKG, what, " ".join(a)))
    end = time.time() + secs
    while time.time() < end:
        if len(re.findall("field: ok " + what, log())) > had: return True
        time.sleep(0.5)
    return False
def pid(): return j.sh("pidof " + j.PKG).strip()
def adj():
    p = pid()
    return j.sh("cat /proc/%s/oom_score_adj" % p).strip() if p else "no process"
def service(): return "ScreenRecordingService" in j.sh("dumpsys activity services " + j.PKG)
def films(): return [f for f in j.sh("find %s -name '*.mp4' -newer %s/TEST_mark" % (FILES, FILES)).split("\n") if f.endswith(".mp4")]
def inside(f):
    j.adb("pull", f, "/tmp/film.mp4", timeout=120)
    out = []
    for k in "va":
        r = subprocess.run(["ffprobe", "-v", "error", "-select_streams", k + ":0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", "/tmp/film.mp4"], capture_output=True, text=True).stdout
        t = [float(x) for x in re.findall(r"^-?[0-9.]+", r, re.M)]
        out.append((len(t), max(t) if t else 0.0))
    return out
def listed(): return j.PKG in "".join(re.findall(r"(?m)^\s*\* Recent #.*$", j.sh("dumpsys activity recents", 60)))
def swipe_away():
    """As a finger does it: the list of recent apps, the app's card thrown upwards. The first card may be another app's."""
    w, h = [int(x) for x in re.findall(r"(\d+)x(\d+)", j.sh("wm size"))[-1]]
    j.key("KEYCODE_APP_SWITCH"); time.sleep(3)
    for i in range(3):
        if not listed(): break
        j.sh("input swipe %d %d %d %d 150" % (w // 2, h * 6 // 10, w // 2, h // 20)); time.sleep(2)
    return not listed()
def case(name, recorder, end_at, swiped=False):
    """24 s are filmed; from 14 s on the storage stands still for 70 s. end_at: so long after Stop Android ends the app; None: it lives on."""
    print("######## " + name, flush=True)
    j.sh("am force-stop " + j.PKG); time.sleep(2)
    j.sh("mkdir -p %s; touch %s/TEST_mark" % (FILES, FILES)); time.sleep(1); j.sh("logcat -c")
    if swiped:      # a swipe before took the app's card away, and the door of these steps leaves none
        j.sh("am start -n %s/com.fadcam.MainActivity" % j.PKG); time.sleep(8)
    step("end"); 
    if not j.check(step("begin", "--es what plain", "--es recorder " + recorder), name + ": the probe began"): return
    step("slow-screen", "--ei ms 70000", "--ei after_ms 14000")
    step("screen-on")
    if not j.check(wait("slow-screen: stands still", 60), name + ": the storage stands still in the take"): return
    time.sleep(10)
    step("screen-off"); stop = time.time()
    j.key("KEYCODE_HOME"); time.sleep(3)
    j.say("INFO", "%s: 3 s after Stop, the app left: Android's number for it %s (900 and more: first to go); the recorder's service there: %s; the recorder done: %s"
          % (name, adj(), service(), "recorder is done" in log()))
    if swiped:
        there = j.check(listed(), name + ": the app is in the list of recent apps")
        was = pid()
        j.check(there and swipe_away(), name + ": it is swiped out of the list")
        j.key("KEYCODE_HOME"); time.sleep(2)
        j.check("slow-screen: written" not in log(), name + ": the last pieces were still being written then")
        now = pid()
        j.say("INFO", "%s: after the swipe: %s, number %s, service there %s" % (name, "the same process" if now == was else "ANDROID ENDED THE APP", adj(), service()))
    if end_at is None:
        gave = wait("recorder is done", 60); at = time.time() - stop
        time.sleep(3)
        j.say("INFO", "%s: the recorder let go %.0f s after Stop (%s), %s; then the number is %s, the service there: %s"
              % (name, at, gave, " ".join(re.findall("all written (?:true|false)", log())), adj(), service()))
        wait("slow-screen: written", 90); time.sleep(3)
    else:
        time.sleep(max(0, stop + end_at - time.time()))
        was, n, s, done, written = pid(), adj(), service(), "recorder is done" in log(), "slow-screen: written" in log()
        j.sh("am kill " + j.PKG); time.sleep(3); now = pid()
        j.say("INFO", "%s: %d s after Stop: number %s, service there %s, the recorder done %s, all written %s; Android's own ending of apps out of sight (am kill): %s"
              % (name, end_at, n, s, done, written, "the app is gone" if now != was else "it is let alone"))
        j.check(not written, name + ": the last pieces were still being written then")
        if now == was: wait("slow-screen: written", 90); time.sleep(3)
    said = re.findall(r"android\.(?:title|text)=\w+ \((.*?)\)", j.sh("dumpsys notification --noredact", 60))
    j.say("INFO", "%s: notifications: %s" % (name, [w for w in said if re.search("ecord|aved", w)]))
    f = films()
    for one in f:
        v, a = inside(one)
        j.say("INFO", "%s: on the card: pictures %d to %.2f s, sound %d to %.2f s" % (name, v[0], v[1], a[0], a[1]))
    last = max([max(inside(one)[0][1], inside(one)[1][1]) for one in f] or [0])
    j.check(last >= 21, "%s: the film goes on to the end of the take (24 s filmed, %.2f s are there)" % (name, last))
    j.sh("logcat -d > /sdcard/l.txt"); j.adb("pull", "/sdcard/l.txt", "%s/log_%s.txt" % (j.OUT, re.sub("[^a-z0-9]+", "_", name.lower())), timeout=120)
time.sleep(1)
for r in ("old", "ours"):
    case(r + ", swiped away", r, None, True)
    case(r + ", lives on", r, None)
    case(r + ", ended while the recorder waits", r, 15)
    case(r + ", ended after it let go", r, 40)
j.crashes("end")
sys.exit(1 if j.counts["FAIL"] else 0)
PY
