"""The first ten seconds: how long from a tap on the icon to a lobby that answers, and into each room and back.

  python3 start_clock.py <walk>          on the cloud emulator (walks at the bottom; it wipes the app). Finds out what waits for what.
  python  start_clock.py read [--to <screen> | --back] <log>...   the numbers out of saved "logcat -v epoch" files, one line each
                                         (the Note 9 entry uses it): the app from its icon, one room's screen, or coming back to the lobby.

The app writes the marks itself (com.fadcam.perf.StartClock; debug builds, only while files/startclock is there).
"""
import re
import sys

LINE = re.compile(r"^\s*(\d+\.\d+)\s+(?:\S+\s+)?(\d+)\s+(\d+)\s+([VDIWEF])\s+(.*?)\s*: (.*)$")
FELT = 100          # a stretch this long, in ms, is felt under a finger
QUIET = 0.7         # answered: this many seconds with no such stretch


def read(text):
    """[(seconds, tag, words)]"""
    out = []
    for l in text.splitlines():
        g = LINE.match(l)
        if g:
            out.append((float(g.group(1)), g.group(5).strip(), g.group(6)))
    return out


def opened(rows, target="MainActivity", asked=None):
    """One opening: milliseconds from the ask to each thing a person sees. asked: words of the START line (the icon's by default)."""
    t0 = None
    for t, tag, w in rows:
        if t0 is None and w.startswith("START u0") and (asked or "SplashActivity") in w:
            t0 = t
    if t0 is None:
        return None
    r = {"first": None, "drawn": None, "touchable": None, "resumed": None, "answers": None, "longest": 0}
    busy = []
    for t, tag, w in rows:
        if tag != "StartClock" or t < t0:
            continue
        ms = round((t - t0) * 1000)
        g = re.match(r"(drawn|touchable|resumed) (\S+)", w)
        if g:
            if g.group(1) == "drawn" and r["first"] is None:
                r["first"] = ms
            if g.group(2) == target and r[g.group(1)] is None:
                r[g.group(1)] = ms
        g = re.match(r"busy (\d+) ms (.*)", w)
        if g:
            busy.append((ms - int(g.group(1)), ms, g.group(2)))
    at = max([x for x in (r["drawn"], r["touchable"]) if x is not None] or [r["resumed"] or 0])
    for a, b, _ in busy:                       # still stuck soon after: not answered yet
        if b - a >= FELT and b > at and a < at + QUIET * 1000:
            at = b
    r["answers"] = at
    r["busy"] = [x for x in busy if x[0] < at + 10000]
    r["longest"] = max([b - a for a, b, _ in r["busy"]] or [0])
    return r


def returned(rows, target="MainActivity"):
    """Back out of a room: counted from the first thing the app did about it."""
    m = [(t, w) for t, tag, w in rows if tag == "StartClock"]
    if not m or not any(w.startswith("resumed " + target) for _, w in m):
        return None
    g = re.match(r"busy (\d+) ms", m[0][1])
    t0 = m[0][0] - (int(g.group(1)) / 1000 if g else 0)
    fake = [(t0, "x", "START u0 back")] + rows
    return opened(fake, target, "back")


def words(r):
    if r is None:
        return "no opening in this log"
    return "first picture %s ms, screen %s ms, answers %s ms; longest stretch %d ms" % (r["first"], r["drawn"] or r["resumed"], r["answers"], r["longest"])


if __name__ == "__main__" and len(sys.argv) > 2 and sys.argv[1] == "read":
    rest, to, home = sys.argv[2:], None, False
    if rest[0] == "--to":
        to, rest = rest[1], rest[2:]
    elif rest[0] == "--back":
        home, rest = True, rest[1:]
    for p in rest:
        rows_ = read(open(p, encoding="utf-8", errors="replace").read())
        print(p, "|", words(returned(rows_) if home else opened(rows_, to, to) if to else opened(rows_)))
    sys.exit(0)


# ── the emulator ──

import subprocess  # noqa: E402
import time  # noqa: E402

import house as h  # noqa: E402
import jbout as j  # noqa: E402

sh, say, find, shot = j.sh, j.say, j.find, j.shot
F = h.F


def mark(stacks):
    f = h.DATA + "/files/startclock"
    sh(("echo stacks > %s" if stacks else ": > %s") % f + "; chmod 666 " + f)


def log(name):
    t = sh("logcat -d -v epoch -s StartClock ActivityManager ActivityTaskManager AndroidRuntime")
    open("%s/%s.log" % (j.OUT, name.replace(" ", "_")), "w", encoding="utf-8").write(t)
    return read(t)


def icon():
    act = sh("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + j.PKG).strip().split("\n")[-1]
    sh("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n " + act)


def tell(name, r, more=5):
    say("INFO", "%s: %s" % (name, words(r)))
    for a, b, w in sorted(r["busy"] if r else [], key=lambda x: x[0] - x[1])[:more]:
        say("INFO", "    %d ms at %d: %s" % (b - a, a, w[:150]))


def shown(rows, target):
    """{ms after the first picture: {words: (top edge, size in percent)}}; words that are there twice are left out."""
    out = {}
    for t, tag, w in rows:
        g = re.match(r"shows (\S+) at (\d+): (.*)", w) if tag == "StartClock" else None
        if not g or g.group(1) != target or int(g.group(2)) in out:
            continue
        d, twice = {}, set()
        for x in g.group(3).split("|"):
            m = re.match(r"(.*)@(-?\d+)x(\d+)$", x)
            if m:
                (twice.add if m.group(1) in d else lambda _: None)(m.group(1))
                d[m.group(1)] = (int(m.group(2)), int(m.group(3)))
        out[int(g.group(2))] = {k: v for k, v in d.items() if k not in twice}
    return out


def steady(name, rows, target="MainActivity", has_work=False):
    """No flat wait before the app's screen, nothing untrue in its first picture, and nothing that moves by itself after it."""
    m = [(t, w) for t, tag, w in rows if tag == "StartClock"]
    a = next((t for t, w in m if w.startswith("created SplashActivity")), None)
    b = next((t for t, w in m if a and w.startswith("created ") and "Splash" not in w), None)
    gap = round((b - a) * 1000) if a and b else None
    say("PASS" if gap is not None and gap < 800 else "FAIL", "%s: the logo waits for nothing (%s ms until the app's screen is begun)" % (name, gap))
    s = shown(rows, target)
    if 0 not in s or 5000 not in s:
        say("FAIL", "%s: what the screen said was not logged %s" % (name, sorted(s)))
        return
    first, last = s[0], s[5000]
    say("INFO", "    first: %s" % ", ".join("%s@%d" % (k, v[0]) for k, v in first.items()))
    say("INFO", "    after: %s" % ", ".join("%s@%d" % (k, v[0]) for k, v in last.items()))
    moved = ["%s %s>%s" % (k, first[k], last[k]) for k in first if k in last
             and (abs(first[k][0] - last[k][0]) > 6 or abs(first[k][1] - last[k][1]) > 3)]
    say("FAIL" if moved else "PASS", "%s: nothing moves by itself after the first picture %s" % (name, moved[:8]))
    if has_work:
        lies = [k for k in first if "Nothing" in k]
        say("FAIL" if lies else "PASS", "%s: the first picture never says there is no work %s" % (name, lies))
        late = [k for k in last if k not in first and "ago" not in k]
        say("FAIL" if len(late) > 2 else "PASS", "%s: the person's work is in the first picture (came later: %s)" % (name, late[:8]))


def seen(rows, more=40):
    for t, tag, w in rows:
        if tag == "StartClock" and w.startswith("seen") and more:
            say("INFO", "        " + w[:330])
            more -= 1


def in_order(name, rows):
    """Everything that happened, with its time from the first line."""
    m = [(t, w) for t, tag, w in rows if (tag == "StartClock" or w.startswith("START")) and not w.startswith("seen")]
    say("INFO", name + ": " + " | ".join("%d %s" % ((t - m[0][0]) * 1000, w[:90]) for t, w in m))


def cold(name, target="MainActivity", stacks=False, filmed=False):
    sh("am force-stop " + j.PKG)
    mark(stacks)
    j.key("KEYCODE_HOME")
    time.sleep(3)
    if filmed:
        p = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 8 /sdcard/TEST_open.mp4"])
        time.sleep(1)
    sh("logcat -c")
    icon()
    time.sleep(12)
    if filmed:
        p.wait()
        j.adb("pull", "/sdcard/TEST_open.mp4", "%s/%s.mp4" % (j.OUT, name.replace(" ", "_")))
    rows = log(name)
    tell(name, opened(rows, target))
    if stacks:
        seen(rows)
    shot(name)
    if stacks:
        steady(name, rows, target, name.startswith("many"))


ROOMS = [("studio", "FaditorEditorActivity"), ("joybrush", "JoyBrushActivity"), ("vislab", "VisLabActivity"), ("textlab", "TextLabActivity"),
         ("avatar", "AvatarRoomActivity"), ("joybot-chat", "ChatAssistantActivity")]


def rooms(name, stacks=False):
    for room, cls in ROOMS:
        h.lobby()
        time.sleep(3)
        for go in (1, 2):
            sh("logcat -c")
            h.door("-e room " + room)
            time.sleep(9)
            rows = log("%s %s %d" % (name, room, go))
            tell("%s: into %s, time %d" % (name, room, go), opened(rows, cls, cls), 3)
            if stacks and go == 1:
                seen(rows, 12)
            sh("logcat -c")
            j.back()
            time.sleep(5)
            rows = log("%s %s back %d" % (name, room, go))
            tell("%s: back from %s, time %d" % (name, room, go), returned(rows), 3)
            if "MainActivity" not in j.front():
                h.lobby()


def taps(name):
    """Real taps in the lobby."""
    for what in ("Open the library", "Search", "Settings"):
        n = find(what, h.lobby())
        if not n:
            say("INFO", "%s: no '%s'" % (name, what))
            continue
        sh("logcat -c")
        j.tap_xy(n.cx, n.cy)
        time.sleep(6)
        in_order("%s: tap %s" % (name, what), log("%s tap %s" % (name, what)))


def states(name):
    """Every way of coming back to the app."""
    cold(name + " closed 1", stacks=True, filmed=True)
    cold(name + " closed 2")
    cold(name + " closed 3")
    j.key("KEYCODE_HOME")
    time.sleep(3)
    sh("logcat -c")
    icon()
    time.sleep(6)
    in_order(name + " still there", log(name + " still there"))
    j.key("KEYCODE_HOME")
    time.sleep(4)
    sh("am kill " + j.PKG)
    time.sleep(2)
    sh("logcat -c")
    icon()
    time.sleep(10)
    in_order(name + " put away by the phone", log(name + " put away"))
    shot(name + " put away")


def walk_first():
    """A stranger's phone: the very first opening, then the empty lobby, every way."""
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    h.fresh()
    h.to_lobby(h.Person("empty"))
    states("empty")
    taps("empty")
    rooms("empty", stacks=True)
    h.fresh()
    sh("d=%s; mkdir -p $d/files; chown $(stat -c %%u:%%g $d) $d/files" % h.DATA)
    cold("just installed", "OnboardingActivity", stacks=True, filmed=True)


def walk_many():
    """Two thousand files, ten projects and six drawings in the folder."""
    h.make_house()
    for n in range(2000):
        h.put("Many/%02d/picture %04d.png" % (n // 100, n), h.picture(100000 + n, 24))
    h.moved_in("many")
    h.settled(h.ALL)
    say("INFO", "files in the folder: %d" % len(h.folder()))
    states("many")
    taps("many")
    rooms("many")


def walk_short():
    """Only the ways in, after the intro was gone through with no folder chosen (also runs on phone33, where Android draws its own first picture)."""
    j.check("MainActivity" in j.front(), "short: the lobby is reached (%s)" % j.front())
    cold("lobby closed 1", stacks=True, filmed=True)
    cold("lobby closed 2")
    cold("lobby closed 3")
    h.fresh()
    sh("d=%s; mkdir -p $d/files; chown $(stat -c %%u:%%g $d) $d/files" % h.DATA)
    cold("just installed", "OnboardingActivity", stacks=True, filmed=True)


if __name__ == "__main__":
    {"first": walk_first, "short": walk_short, "many": walk_many}[sys.argv[1]]()
    j.finish()
