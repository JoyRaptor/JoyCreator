"""SH2-f: the six short films Google Play asks for, one for each kind of background service the app declares: the person starts it,
its notification shows, the person ends it. Files only ($OUT/films); nothing is sent anywhere.
Every film is checked while it is made: Android itself must say the service is in the foreground, of the declared kind, with a
notification of this app; without that the line is a FAIL and the film is not to be used.
Afterwards a ring marks each tap and a strip under the picture says what is happening (the app's own picture is not covered).
Emulator only. Run by scripts/capture_fgs_films.sh; FILMS=camera,microphone picks some."""
import os
import re
import signal
import subprocess
import sys
import time

import jbout as j
from PIL import Image, ImageDraw, ImageFont

FILMS = os.path.join(j.OUT, "films")
os.makedirs(FILMS, exist_ok=True)
SERVICE = {"dataSync": ("ExportService", "RemoteStreamService"), "mediaPlayback": ("PlaybackService",), "mediaProjection": ("ScreenRecordingService",),
           "camera": ("RecordingService",), "microphone": ("VoiceRecordService",), "specialUse": ("AnnotationService", "VisOverlayService")}
W, H = 1080, 2220


class Film:
    """One recording, with its taps and words written down as they happen."""

    def __init__(self, name, title):
        self.name, self.title, self.marks, self.words = name, title, [], []

    def __enter__(self):
        j.sh("rm -f /sdcard/film.mp4")
        self.rec = subprocess.Popen(["adb", "shell", "screenrecord --bit-rate 6000000 --time-limit 175 /sdcard/film.mp4"])
        for _ in range(20):
            time.sleep(.25)
            if j.sh("ls /sdcard/film.mp4 2>/dev/null").strip():
                break
        self.t0 = time.time()
        self.say(self.title)
        time.sleep(2)
        return self

    def now(self):
        return time.time() - self.t0

    def say(self, words):
        self.words.append((self.now(), words))

    def tap(self, x, y, words=None, wait=2.5):
        if words:
            self.say(words)
            time.sleep(1.6)
        self.marks.append((self.now(), x, y))
        time.sleep(.35)
        j.tap_xy(x, y)
        time.sleep(wait)

    def press(self, label, words=None, wait=2.5, exact=True, tries=4, up=False):
        """Tap the control with this label; a FAIL line when it is not on the screen."""
        for _ in range(tries):
            nodes = j.ui()
            n = j.find(label, nodes, True) or (None if exact else j.find(label, nodes))
            if n:
                self.tap(n.cx, n.cy, words, wait)
                return n.cx, n.cy
            time.sleep(1.5)
        j.shot(self.name + "_no_" + label)
        j.say("FAIL", "%s: '%s' is not on the screen: %s" % (self.name, label, [n.text or n.desc for n in j.ui() if n.text or n.desc][:30]))
        return False

    def notification(self, kind, words):
        """The shade comes down with the app's notification in it, and Android agrees about the service."""
        self.say(words)
        running(self.name, kind)
        if kind != "dataSync":                               # an export keeps the emulator so busy that a finger left the shade half open
            j.swipe(W // 2, 6, W // 2, 1500, 500)
            time.sleep(1)
        j.sh("cmd statusbar expand-notifications")
        time.sleep(10 if kind == "dataSync" else 3.5)
        j.shot(self.name + "_notification")
        # asked of Android, not read off the screen: with a clock or a bar moving in the shade that reading took most of a minute
        front = j.sh("dumpsys window | grep mCurrentFocus")
        j.check("NotificationShade" in front, "%s: the shade with the notification is in the film: %s" % (self.name, front.strip()[-90:]))
        time.sleep(3)
        shut_shade()

    def __exit__(self, *_):
        time.sleep(2)
        end = self.now()
        j.sh("pkill -INT screenrecord")
        try:
            self.rec.wait(20)
        except subprocess.TimeoutExpired:
            self.rec.send_signal(signal.SIGTERM)
        time.sleep(2)
        raw = os.path.join(FILMS, "raw_%s.mp4" % self.name)
        j.adb("pull", "/sdcard/film.mp4", raw, timeout=180)
        ok = os.path.exists(raw) and os.path.getsize(raw) > 50000
        if j.check(ok, "%s: the film was recorded (%.0f s)" % (self.name, end)):
            self.finish(raw, end)
        j.crashes(self.name)

    def finish(self, raw, end):
        """Rings on the taps and a strip of words below the picture."""
        w, h = 720, 1480
        bar = 170
        ring = os.path.join(FILMS, "ring.png")
        im = Image.new("RGBA", (120, 120))
        ImageDraw.Draw(im).ellipse((8, 8, 112, 112), fill=(255, 0, 170, 60), outline=(255, 0, 170, 255), width=8)
        im.save(ring)
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 30)
        args = ["ffmpeg", "-loglevel", "error", "-y", "-i", raw, "-loop", "1", "-i", ring]
        chain = "[0:v]fps=30,scale=%d:%d,tpad=stop_mode=clone:stop_duration=60,pad=%d:%d:0:0:color=0x101014[v0]" % (w, h, w, h + bar)
        last, k = "v0", 0
        for i, (t, words) in enumerate(self.words):
            until = self.words[i + 1][0] if i + 1 < len(self.words) else end
            p = os.path.join(FILMS, "%s_%d.png" % (self.name, i))
            strip = Image.new("RGB", (w, bar), (16, 16, 20))
            lines, line = [], ""
            for word in words.split():
                if font.getlength(line + " " + word) > w - 60:
                    lines.append(line)
                    line = word
                else:
                    line = (line + " " + word).strip()
            d = ImageDraw.Draw(strip)
            for q, s in enumerate(lines + [line]):
                d.text((30, 22 + q * 42), s, fill=(240, 240, 245), font=font)
            strip.save(p)
            args += ["-loop", "1", "-i", p]
            k += 1
            chain += ";[%s][%d:v]overlay=0:%d:enable='between(t,%.2f,%.2f)'[w%d]" % (last, i + 2, h, t, until, k)
            last = "w%d" % k
        for t, x, y in self.marks:
            k += 1
            # one ring picture serves every tap, so it is split off anew each time
            chain += ";[1:v]copy[r%d];[%s][r%d]overlay=%d:%d:enable='between(t,%.2f,%.2f)'[w%d]" % (
                k, last, k, x * w / W - 60, y * h / H - 60, t, t + .8, k)
            last = "w%d" % k
        out = os.path.join(FILMS, "foreground-service-%s.mp4" % self.name)
        args += ["-filter_complex", chain, "-map", "[%s]" % last, "-t", "%.2f" % end, "-c:v", "libx264", "-crf", "23", "-pix_fmt", "yuv420p",
                 "-movflags", "+faststart", out]
        r = subprocess.run(args, capture_output=True, text=True)
        j.check(r.returncode == 0 and os.path.getsize(out) > 50000, "%s: the finished film is written %s" % (self.name, r.stderr[-300:]))


def shut_shade():
    j.sh("cmd statusbar collapse")
    time.sleep(1.5)


def running(name, kind):
    """Android's own list: a foreground service of this app, of this kind, with a notification."""
    said, found = "", False
    for _ in range(8):
        said = j.sh("dumpsys activity services " + j.PKG)
        for block in said.split("* ServiceRecord{")[1:]:
            if "isForeground=true" not in block:
                continue
            who = block.split("\n")[0]
            j.say("INFO", "%s: in the foreground: %s" % (name, who[:120]))
            found = found or any("." + k in who for k in SERVICE[kind])
        if found:
            break
        time.sleep(1)
    j.check(found, "%s: Android lists the foreground service of the kind %s" % (name, kind))
    note = j.sh("dumpsys notification --noredact")
    j.check("pkg=" + j.PKG in note, "%s: the app's notification is up" % name)


def gone(name, seconds=20):
    for _ in range(seconds):
        if "isForeground=true" not in j.sh("dumpsys activity services " + j.PKG):
            break
        time.sleep(1)
    j.check("isForeground=true" not in j.sh("dumpsys activity services " + j.PKG), "%s: the service ends when the person ends it" % name)


def home():
    j.key("KEYCODE_HOME")
    time.sleep(2)


def main_tab(n, wait=9):
    j.sh("am force-stop " + j.PKG)
    j.sh("am start -n %s/com.fadcam.MainActivity --ei navigate_to_tab %d" % (j.PKG, n))
    time.sleep(wait)
    quiet()


def quiet():
    for label in ("Got it", "Not now", "Skip"):
        n = j.find(label, None, True)
        if n:
            j.tap_xy(n.cx, n.cy)
            time.sleep(1.2)


def camera():
    main_tab(0)
    with Film("camera", "Recording a video. The person opens Capture.") as f:
        at = f.press("Start recording", "They press Record. The camera service starts.", 8)
        if not at:
            return
        home()
        f.say("They go to another app: the recording carries on, as they asked.")
        time.sleep(3)
        f.notification("camera", "The notification says it is recording for as long as it does.")
        j.sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
        time.sleep(3)
        f.tap(*at, "Back in the app, they press Stop. The service and its notification end.", 6)
        gone("camera")


def microphone():
    main_tab(0)
    with Film("microphone", "Recording a voice note. The person opens Capture.") as f:
        f.press("Record sound only", "They choose sound only.", 3)
        at = f.press("Record", "They press Record. The microphone service starts.", 7)
        if not at:
            return
        home()
        f.say("They go to another app: the recording carries on, as they asked.")
        time.sleep(3)
        f.notification("microphone", "The notification says it is recording for as long as it does.")
        j.sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
        time.sleep(3)
        f.tap(*at, "Back in the app, they press Stop. The service and its notification end.", 6)
        gone("microphone")


def media_projection():
    main_tab(0)
    with Film("mediaProjection", "Recording the screen. The person opens Capture.") as f:
        f.press("Record the screen", "They choose the screen.", 3)
        at = f.press("Start recording", "They press Record.", 4)
        if not at:
            return
        for label in ("Start now", "Start"):
            n = j.find(label, None, True)
            if n:
                f.tap(n.cx, n.cy, "Android asks every time. They agree, and only then does the service start.", 6)
                break
        else:
            j.shot("mediaProjection_no_question")
            j.say("FAIL", "mediaProjection: Android's question did not come")
        home()
        f.say("The screen is being recorded, whatever app is open.")
        time.sleep(3)
        f.notification("mediaProjection", "The notification says so, and can stop it.")
        j.sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
        time.sleep(3)
        f.tap(*at, "They press Stop. The service and its notification end.", 6)
        gone("mediaProjection")


def sounding():
    """Android has a sound of the app's going."""
    pids = j.sh("pidof " + j.PKG).split()
    return any("state:started" in l and any("/%s" % p in l for p in pids) for l in j.sh("dumpsys audio").splitlines() if "AudioPlaybackConfiguration" in l)


def media_playback():
    j.sh("am force-stop " + j.PKG)
    j.sh("am start -n %s/com.fadcam.MainActivity --es open_overlay library" % j.PKG)
    time.sleep(10)
    quiet()
    with Film("mediaPlayback", "Playing a video with the screen off. The person opens their Library.") as f:
        if not f.press("Evening sky", "They open a video, and it plays.", 6, exact=False):
            return
        f.tap(W // 2, H // 2, None, 1.5)                     # paused while they ask: Android cannot read the screen of a playing video
        j.shot("mediaPlayback_player")
        if f.press("Joybot", "They ask Joybot for what a video can do.", 4, exact=False):
            f.say("They look along his row for: Play with screen off.")
            for turn in range(12):                           # some twenty buttons along: ten slow slides, a look, two more; then back
                for _ in range(10 if turn == 0 else 2 if turn < 6 else 1):
                    j.swipe(*((1000, 2010, 220, 2010, 600) if turn < 6 else (300, 2010, 900, 2010, 600)))   # (a quick one counts as a tap)
                    time.sleep(.3)
                n = j.find("Play with screen off")
                if n and 200 < n.cx < W - 40:
                    break
            f.press("Play with screen off", "They choose: keep playing with the screen off.", 4, exact=False)
            j.shot("mediaPlayback_chosen")
            j.back()
        for _ in range(3):                                   # a tap in the middle plays, or first only brings the buttons
            if sounding():
                break
            f.tap(W // 2, H // 2, None, 2.5)
        j.check(sounding(), "mediaPlayback: the video plays as they leave it")
        f.say("They leave the player, and the sound carries on.")
        home()
        time.sleep(3)
        f.notification("mediaPlayback", "The notification shows what plays, with Pause and Stop.")
        f.say("The screen goes off, and the sound still plays.")
        j.key("KEYCODE_POWER")
        time.sleep(4)
        j.key("KEYCODE_WAKEUP")
        time.sleep(1)
        j.key("KEYCODE_MENU")
        time.sleep(2)
        j.sh("cmd statusbar expand-notifications")
        time.sleep(2)
        arrows = [m for m in j.ui() if (m.desc or m.text) == "Expand"]    # Stop is behind the notification's little arrow; ours is the lowest
        if arrows:
            n = max(arrows, key=lambda m: m.cy)
            f.tap(n.cx, n.cy, "They open the notification.", 2)
        f.press("Stop", "They press Stop. The service and its notification end.", 4, tries=2)
        shut_shade()
        gone("mediaPlayback")


def data_sync():
    # the video becomes a project the way a person brings one in: Share > Joy Creator
    vid = re.search(r"_id=(\d+)", j.sh("content query --uri content://media/external/video/media --projection _id:_display_name | grep Evening"))
    if not vid:
        return j.say("FAIL", "dataSync: the made-up video is not on the phone")
    j.sh("am force-stop " + j.PKG)
    j.sh("am start -a android.intent.action.SEND -t video/mp4 --grant-read-uri-permission --eu android.intent.extra.STREAM "
         "content://media/external/video/media/%s -n %s/com.fadcam.joyfolder.studio.ShareInActivity" % (vid.group(1), j.PKG))
    time.sleep(8)
    n = j.find("Start a project with it")
    if n:
        j.tap_xy(n.cx, n.cy)
    time.sleep(14)
    quiet()
    j.shot("dataSync_project")
    with Film("dataSync", "Exporting a video. The person has a project open in Studio.") as f:
        n = next((m for m in j.ui() if m.rid.endswith("btn_export")), None) or j.find("Export")
        if not n:
            j.shot("dataSync_no_export")
            return j.say("FAIL", "dataSync: no Export button")
        f.tap(n.cx, n.cy, "They press Export.", 4)
        if not f.press("Export Now", "They start it. The export runs as a service, so it is not lost.", 5, exact=False):
            return
        home()
        f.say("They can use another app meanwhile.")
        time.sleep(1.5)
        f.notification("dataSync", "The notification shows how far it is.")
        f.say("When the film is finished, the service ends by itself.")
    gone("dataSync", 420)                                    # not filmed: Android's recorder stops at three minutes
    with Film("dataSync-remote", "The film is ready, and the service has ended.") as f:
        j.sh("cmd statusbar expand-notifications")
        time.sleep(4)
        shut_shade()
        j.sh("am start -n %s/com.fadcam.MainActivity --ei navigate_to_tab 2" % j.PKG)
        f.say("Remote: watching or steering this phone's camera from the person's own computer.")
        time.sleep(6)
        if f.press("Turn Remote on", "They turn Remote on. The service keeps it reachable on their own Wi-Fi.", 7, exact=False):
            home()
            f.notification("dataSync", "The notification says Remote is on.")
            j.sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
            time.sleep(3)
            f.press("Turn Remote off", "They turn it off. The service and its notification end.", 5, exact=False)
        gone("dataSync")
    one_film("dataSync", "dataSync-remote")


def one_film(first, second):
    """Two halves become the one film for a kind of service."""
    a, b = (os.path.join(FILMS, "foreground-service-%s.mp4" % n) for n in (first, second))
    both = os.path.join(FILMS, "both.mp4")
    r = subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", a, "-i", b, "-filter_complex", "[0:v][1:v]concat=n=2:v=1[v]", "-map", "[v]",
                        "-c:v", "libx264", "-crf", "23", "-pix_fmt", "yuv420p", "-movflags", "+faststart", both], capture_output=True, text=True)
    if j.check(r.returncode == 0, "%s: the two halves are one film %s" % (first, r.stderr[-200:])):
        os.replace(both, a)
        os.remove(b)


FAN = os.environ.get("FAN", "")


def special_use():
    # a drawing and the moving music picture at once stop the emulator, so each has its half
    floated("specialUse", "Drawing on the screen. The person is in the lobby.", "draw")
    floated("specialUse-music", "A floating music picture. The person is in the lobby.", "visualiser")
    one_film("specialUse", "specialUse-music")


def floated(name, title, what):
    main_tab(0)
    j.sh("am force-stop " + j.PKG)
    j.sh("am start -n %s/com.fadcam.SplashActivity" % j.PKG)
    time.sleep(10)
    quiet()
    pill = None
    for _ in range(20):                                # the lobby's dial, turned to the Capture room
        pill = next((m for m in j.ui() if m.rid.endswith("lobby_hero_overlay")), None)
        if pill:
            break
        j.swipe(950, 700, 120, 700, 350)
        time.sleep(3)
    if not pill:
        j.shot(name + "_no_pill")
        return j.say("FAIL", "%s: no overlay button in the lobby's Capture room" % name)
    with Film(name, title) as f:
        f.tap(pill.cx, pill.cy, "They turn on the floating controls (allowed once in Android's settings).", 6)
        home()
        if what == "draw":
            f.notification("specialUse", "The notification shows for as long as the controls float.")
        where = tab_place()
        f.tap(where[0], where[1], "They open the controls over another app.", 3)
        j.shot(name + "_open")
        spots = fan_places()
        if what not in spots:
            j.say("FAIL", "%s: the controls' buttons were not found" % name)
        elif what == "draw":
            f.tap(*spots["draw"], "They choose Draw, and draw on the screen.", 3)
            f.say("The drawing sits on top of whatever is on the screen.")
            j.swipe(250, 700, 800, 1000, 900)
            j.swipe(800, 700, 250, 1000, 900)
            time.sleep(2)
        else:
            f.tap(*spots[what], "They float a music picture over the screen. It moves with the sound.", 7)
        j.shot(name + "_shows")
        f.notification("specialUse", "It has its own notification, and can be ended from there.")
        j.sh("am start -n %s/com.fadcam.SplashActivity" % j.PKG)
        time.sleep(5)
        j.shot(name + "_end")


def windows():
    """The app's floating windows, as Android lists them: [(name, left, top, right, bottom)]."""
    said = j.sh("dumpsys window windows")
    out = []
    for block in said.split("Window #")[1:]:
        if j.PKG not in block or "ty=APPLICATION_OVERLAY" not in block:
            continue
        m = re.search(r"\bframe=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block) or re.search(r"mFrame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
        if m:
            out.append(tuple(map(int, m.groups())))
    j.say("INFO", "floating windows: %s" % out)
    return out


def tab_place():
    small = [w for w in windows() if w[2] - w[0] < 400 and w[3] - w[1] < 700]
    if small:
        x0, y0, x1, y1 = small[0]
        return min(W - 14, max(14, (x0 + x1) // 2)), (y0 + y1) // 2
    return W - 16, 1155


def fan_places():
    """The open fan's buttons by id. Android's screen reader dump holds floating windows only when asked for all of them."""
    j.sh("uiautomator dump --windows /sdcard/all.xml", 40)
    xml = j.sh("cat /sdcard/all.xml")
    spots = {}
    for m in re.finditer(r'resource-id="[^"]*:id/fan_(\w+)"[^>]*bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', xml):
        x0, y0, x1, y1 = map(int, m.groups()[1:])
        if x1 > x0:
            spots[m.group(1)] = ((x0 + x1) // 2, (y0 + y1) // 2)
    j.say("INFO", "the fan's buttons: %s" % spots)
    return spots


ALL = {"camera": camera, "microphone": microphone, "mediaProjection": media_projection, "dataSync": data_sync,
       "mediaPlayback": media_playback, "specialUse": special_use}
for name in (os.environ.get("FILMS") or ",".join(ALL)).split(","):
    try:
        ALL[name]()
    except Exception as e:                                                      # one film's trouble must not cost the others
        j.shot(name + "_stopped")
        j.say("FAIL", "%s: stopped: %r" % (name, e))
    j.sh("am force-stop " + j.PKG)
    shut_shade()
sys.exit(1 if j.counts["FAIL"] else 0)
