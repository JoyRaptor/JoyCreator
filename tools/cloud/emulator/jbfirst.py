"""JoyBrush's first five minutes on a fresh install, as three people: an impatient artist, a toddler, a pro.

  python3 jbfirst.py <walk>      walks: see WALKS at the bottom. Needs adb, $OUT, $PKG. Uses jbout.py's helpers.

Every touch a person makes goes through Person.tap/draw/hold, which counts it; doubt() writes down a moment where the
screen does not say what to do next. Totals per goal go to $OUT/result.txt as "TOUCHES <who> <goal>: n".
"""
import math
import random
import re
import struct
import sys
import threading
import time

import jbout as j
from jbout import (back, changed, check, crashes, find, front, in_jb, note_words, page_box, pixels, say, sh, shot,
                   step, stroke, swipe, tap_xy, ui)

j.counts.setdefault("DOUBT", 0)
j.counts.setdefault("TOUCHES", 0)


class Person:
    def __init__(self, who):
        self.who, self.n, self.log = who, 0, []

    def goal(self, name):
        self.done()
        self.name, self.n, self.log = name, 0, []

    def done(self):
        if self.log:
            say("TOUCHES", "%s, %s: %d (%s)" % (self.who, self.name, self.n, ", ".join(self.log)))
        self.log = []

    def doubt(self, words):
        say("DOUBT", "%s, %s: %s" % (self.who, self.name, words))

    def count(self, what):
        self.n += 1
        self.log.append(what)

    def tap(self, words, nodes=None, exact=False, wait=2.0, call=None):
        n = find(words, nodes, exact)
        if not n:
            say("INFO", "%s, %s: nothing on the screen says '%s'" % (self.who, self.name, words))
            return False
        self.count(call or words)
        tap_xy(n.cx, n.cy)
        time.sleep(wait)
        return True

    def at(self, x, y, what, wait=1.5):
        self.count(what)
        tap_xy(int(x), int(y))
        time.sleep(wait)

    def draw(self, *a, ms=600, wait=1.5):
        self.count("draw")
        stroke(*a, ms=ms)
        time.sleep(wait)


def seen(name):
    """A picture and the words on the screen, so what a stranger reads is on record."""
    nodes = step(name, look=True, expect_jb=False)
    words = [n.text for n in nodes if n.text]
    say("INFO", "%s, words on screen: %s" % (name, " / ".join(words)[:900]))
    return nodes


def fresh():
    """As just installed: every setting, drawing and folder choice gone."""
    sh("am force-stop " + j.PKG)
    sh("pm clear " + j.PKG)
    # a real phone has its file picker (the harness switches it off to skip the folder step)
    sh("pm enable com.android.documentsui; pm enable com.google.android.documentsui")
    sh("logcat -c")
    time.sleep(2)
    act = sh("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + j.PKG).strip().split("\n")[-1]
    sh("am start -W -n " + act)
    time.sleep(8)


def to_lobby(p, look=False):
    p.goal("open the app to the lobby")
    up = False
    for i in range(45):         # (the biggest text and Android 13's folder page make it up to 14 steps)
        if "com.fadcam.MainActivity" in front():
            break
        nodes = seen("intro %d" % (i + 1)) if look else ui()
        # the folder step's picker: ALLOW (the question), the test folder's own button, then one step deeper each time
        # (Android 13 names the test folder in its path once it is inside, and has one button for every folder)
        inside = ("USE THIS FOLDER",) if find("Files in JoyCreatorTest", nodes) else ()
        for w in inside + ("=ALLOW", "Let me in", "Start creating", 'ALLOW ACCESS TO "JOYCREATORTEST"', "JoyCreatorTest", "=Documents",
                  "Make my Joy Creator folder", "Continue", "Not now", "Skip", "Got it"):
            n = find(w.strip("="), nodes, w[0] == "=")
            if n and w == "Make my Joy Creator folder" and n.cy > j.size()[1] * .92:
                n = None        # half under the edge: a person draws it up first
            if n:
                p.count(w.strip("="))
                tap_xy(n.cx, n.cy)
                time.sleep(4)
                up = False
                break
        else:
            up = not up         # a page taller than the screen has its button below: up first, then on to the next page
            w, h = j.size()     # (a room walked at half size has a screen of 540 x 960)
            swipe(*[int(v) for v in ((w * .5, h * .7, w * .5, h * .25, 400) if up else (w * .85, h * .6, w * .15, h * .6, 300))])
            p.count("swipe")
            time.sleep(3)
            if i == 0:          # (its button is what a person looks for there)
                swipe(int(w * .5), int(h * .7), int(w * .5), int(h * .25), 400)
                time.sleep(3)
                shot("the foot of the first page")
    time.sleep(3)
    if not check("com.fadcam.MainActivity" in front(), "%s: the lobby is reached (front: %s)" % (p.who, front())):
        p.done()                # what was pressed on the way, the last picture and its words
        shot("not in the lobby")
        say("INFO", "on the screen: " + " | ".join(str(n.text or n.desc) for n in ui() if n.text or n.desc)[:900])
        j.finish()


def swipe_names(n):
    """The lobby's room names, a little along: at the height they stand (bigger text puts them lower)."""
    w, h = j.size()
    at = find("STUDIO", n, True)
    y = at.cy if at and at.cy < h * .4 else getattr(swipe_names, "y", int(h * .117))
    swipe_names.y = y
    swipe(int(w * .85), y, int(w * .35), y, 250)


def to_page(p, look=False):
    p.goal("lobby to the first stroke")
    nodes = seen("lobby as it opens") if look else ui()
    for i in range(6):
        n = find("New drawing", nodes) or find("Start drawing", nodes)
        if n:
            break
        n = find("JoyBrush", nodes) or find("Joy Brush", nodes)
        if n:
            p.count("JoyBrush")
            tap_xy(n.cx, n.cy)
            n = None
            time.sleep(3)
            if in_jb():
                break
            nodes = seen("lobby after JoyBrush") if look else ui()
            continue
        p.count("swipe rooms")
        swipe(900, 900, 200, 900, 250)
        time.sleep(2)
        nodes = seen("lobby swiped %d" % i) if look else ui()
    if not in_jb() and find("New drawing"):
        p.tap("New drawing", wait=6)
    ok = bool(j.wait_page())
    check(ok, "%s: the page is up" % p.who)
    time.sleep(2)
    return ok


def ink(fn, wait=2.5):
    a = pixels()
    fn()
    time.sleep(wait)
    return 100 * changed(a, pixels())


def walk_recon():
    """What a stranger sees, screen by screen, and every door the three of them would try first."""
    p = Person("stranger")
    fresh()
    to_lobby(p, look=True)
    if not to_page(p, look=True):
        j.finish()
    seen("the page on day one")
    say("INFO", "first stroke shows %.2f %%" % ink(lambda: p.draw(.1, .3, .9, .4)))
    p.draw(.1, .5, .9, .5, ms=150)
    seen("after two strokes")
    p.goal("look into every door")
    for name, act in (("colour", "tap:tap to pick, or drag"), ("size", "tap:drag up or down, or tap for a slider"),
                      ("tools", "tap:boards, rulers and guides"), ("pin", "tap:Pin a reference"),
                      ("layers", "tap:=Layers"), ("joybot", "tap:ask it to add layers"),
                      ("brushes", "tap:tap again for the brushes")):
        j.do(act)
        seen("door " + name)
        if not in_jb():
            back()
        back()
        time.sleep(1)
        if not in_jb():
            say("INFO", "Back after %s left JoyBrush: %s" % (name, front()))
            j.reopen(False)
    p.tap("Home", wait=4)
    seen("lobby after the first drawing")
    p.done()


# ---- real fingers: several at once, on curves, with pressure (input swipe can do none of these)

DEV = None


def fingers_ready():
    """Finds the touch screen and its ranges; needs root, which the emulator's own images allow."""
    global DEV
    if DEV:
        return True
    j.adb("root")
    time.sleep(3)
    j.adb("wait-for-device", timeout=60)
    best = None
    for part in sh("getevent -lp").split("add device")[1:]:
        dev = re.search(r"(/dev/input/event\d+)", part)
        r = {k: int(v) for k, v in re.findall(r"(ABS_MT_\w+)\s*:.*?max (\d+)", part)}
        if dev and "ABS_MT_POSITION_X" in r:
            # the emulator has one touch panel per display; the phone's own screen is number 1
            if re.search(r'name:\s*"[^"]*multi_touch_1"', part) or not best:
                best = (dev.group(1), r)
    DEV = best
    say("INFO", "touch screen: %s" % (DEV,))
    return bool(DEV)


def fingers(frames, tool=0, at_once=False):
    """frames: a list of {finger: (x, y, pressure 0..1)}, about 10 ms each; a finger missing from a frame is up.
    tool 1 is a pen. at_once: all of them in one go, as fast as the panel takes them."""
    dev, r = DEV
    w, h = j.size_now
    pmax = r.get("ABS_MT_PRESSURE", 0)

    def ev(t, c, v):
        return struct.pack("<qqHHi", 0, 0, t, c, v)
    down, out = set(), []
    for f in frames + [{}]:
        b = b""
        for k in sorted(down - set(f)):
            b += ev(3, 0x2f, k) + ev(3, 0x39, -1)
        for k, (x, y, p) in sorted(f.items()):
            b += ev(3, 0x2f, k)
            if k not in down:
                b += ev(3, 0x39, 100 + k) + ev(3, 0x37, tool)
            b += ev(3, 0x35, int(x * r["ABS_MT_POSITION_X"] / w)) + ev(3, 0x36, int(y * r["ABS_MT_POSITION_Y"] / h))
            if pmax:
                b += ev(3, 0x3a, max(1, int(p * pmax)))
        if bool(f) != bool(down):
            b += ev(1, 0x14a, 1 if f else 0)
        down = set(f)
        out.append(b + ev(0, 0, 0))
    size = max(len(b) for b in out)
    # every frame the same length: a harmless event repeated before the frame's end mark
    raw = b"".join(b[:-24] + ev(4, 4, 0) * ((size - len(b)) // 24) + b[-24:] for b in out)
    open("/tmp/touch.bin", "wb").write(raw)
    j.adb("push", "/tmp/touch.bin", "/data/local/tmp/touch.bin")
    if at_once:
        sh("dd if=/data/local/tmp/touch.bin of=%s bs=%d 2>/dev/null" % (dev, size), 120)
        return
    sh("i=0; while [ $i -lt %d ]; do dd if=/data/local/tmp/touch.bin of=%s bs=%d skip=$i count=1 2>/dev/null; i=$((i+1)); done"
       % (len(out), dev, size), 120)


def wave(y, amp=60, n=70, x0=.17, x1=.85, press=None):
    """One hand-drawn wavy line across the page at height y (a share of the screen)."""
    w, h = j.size_now
    return [{0: (w * (x0 + (x1 - x0) * i / n), h * y + amp * math.sin(i / n * 6.3), press(i / n) if press else .5)} for i in range(n + 1)]


def walk_swatches():
    """The same finger line with each brush a stranger might be handed first, to choose by eye."""
    p = Person("swatches")
    fresh()
    to_lobby(p)
    to_page(p)
    p.goal("brush by brush")
    if not check(fingers_ready(), "the touch screen can be driven with several fingers"):
        return
    y = .20
    for name in ("Ink", "Sable", "Pencil", "Bristle", "Flat Paint", "Marker", "Soft air"):
        if name != "Ink":
            check(j.pick_brush(name), "%s is found" % name)
        say("INFO", "%s changed %.2f %% of the page" % (name, ink(lambda: fingers(wave(y)), 4)))
        y += .085
    seen("swatches")


def walk_toddler():
    """A small child: smears with the whole hand, taps everything, leans on the glass."""
    p = Person("toddler")
    fresh()
    to_lobby(p)
    to_page(p)
    if not check(fingers_ready(), "the touch screen can be driven with several fingers"):
        return
    w, h = j.size_now
    p.goal("smear with one finger")
    say("INFO", "smear shows %.2f %%" % ink(lambda: [fingers(wave(.35, 200, 50)), fingers(wave(.5, 200, 50))]))
    seen("smeared")
    p.goal("lean on the glass with a whole hand")
    hand = [(.30, .60), (.40, .50), (.52, .47), (.64, .50), (.74, .60)]
    fingers([{i: (w * x, h * y, .5) for i, (x, y) in enumerate(hand)}] * 200)
    time.sleep(2)
    seen("a whole hand held still")
    p.goal("smear with the whole hand")
    for k in range(3):
        fingers([{i: (w * (x + .2 * math.sin(t / 14 + k)), h * (y + .16 * math.cos(t / 11 + k)), .5)
                  for i, (x, y) in enumerate(hand)} for t in range(80)])
        time.sleep(1)
        seen("whole hand smear %d" % (k + 1))
    say("INFO", "a finger line still shows %.2f %%" % ink(lambda: fingers(wave(.6))))
    seen("a line after the smears")
    p.goal("tap everything")
    rnd = random.Random(4)
    for i in range(40):
        x, y = int(w * rnd.uniform(.01, .99)), int(h * rnd.uniform(.02, .98))
        p.at(x, y, "tap", wait=.35)
        if not in_jb():
            say("DOUBT", "toddler: tap %d at %d,%d left JoyBrush for %s" % (i, x, y, front()))
            shot("left")
            back()
            if not in_jb():
                j.reopen(False)
    crashes("tapping everything")
    seen("after tapping everything")
    p.done()


def walk_artist():
    """An impatient artist: colour, size, undo, a photo underneath, save and share, each counted."""
    p = Person("artist")
    fresh()
    to_lobby(p)
    to_page(p)
    p.draw(.1, .2, .9, .3)
    p.goal("another colour")
    p.tap("tap to pick, or drag")
    seen("colour open")
    back()
    p.goal("a bigger brush")
    p.tap("drag up or down, or tap for a slider")
    seen("size open")
    back()
    p.goal("undo")
    a = pixels()
    p.draw(.1, .5, .9, .5)
    p.tap("Undo (or tap")
    check(changed(a, pixels()) < .002, "artist: one tap undoes the last line")
    p.goal("a photo underneath")
    p.tap("Layers", exact=True)
    n = seen("layers open")
    if not find("picture", n) and not find("photo", n):
        p.doubt("the layers column has no way to add a photo")
    p.tap("Layers", exact=True)
    p.tap("ask it to add layers", call="Joybot")
    seen("joybot menu")
    p.tap("Files")
    seen("files rows")
    p.tap("Bring in pictures\u2026")
    seen("the picture picker")
    if not in_jb():
        back()
    if not in_jb():
        j.reopen(False)
    p.goal("share it")
    p.tap("ask it to add layers", call="Joybot")
    if not find("Share a picture\u2026"):     # the menu opens on the group used last
        p.tap("Files")
    got = p.tap("Share a picture\u2026", wait=6)
    seen("share sheet")
    check(got and not in_jb(), "artist: the drawing goes to Android's share sheet (front: %s)" % front())
    if not got:
        p.doubt("no Share anywhere in JoyBrush")
    back()
    if not in_jb():
        j.reopen(False)
    p.goal("get out, and find it again")
    p.tap("Home", wait=5)
    seen("lobby with the drawing")
    p.done()


def walk_pro():
    """A pro in a hurry: a big canvas, pressure, layers, a favourite brush."""
    p = Person("pro")
    fresh()
    to_lobby(p)
    p.goal("a big canvas")
    n = find("New drawing")
    if n:
        p.count("hold New")
        swipe(n.cx, n.cy, n.cx, n.cy, 1100)
        time.sleep(2)
        hold = seen("hold New")
        back()
        check(bool(find("From a photo", hold)), "pro: holding New asks the page size")
    else:
        p.doubt("nothing in the lobby says New drawing")
    to_page(p)
    p.goal("pressure")
    if fingers_ready():
        fingers(wave(.35, press=lambda t: .05 + .95 * math.sin(t * 3.1416)), tool=1)
        time.sleep(3)
        seen("pressure line")
    p.goal("a new layer")
    p.tap("Layers", exact=True)
    p.tap("Add a layer above")
    seen("layer added")
    p.goal("a favourite brush")
    p.tap("tap again for the brushes")
    n = seen("brush drawer")
    if find("Star Pencil", n):
        p.tap("Star Pencil", n)
        p.tap("Your starred brushes")
        for _ in range(6):       # the emulator can stand still for seconds while it draws the previews
            n = ui()
            if not find("Marker. Hold", n):
                break
            time.sleep(3)
        n = seen("Mine")
        check(bool(find("Pencil. Hold", n)) and not find("Marker. Hold", n), "pro: Mine holds the starred brush and not the rest")
    if not find("star", n) and not find("favourite", n):
        p.doubt("nothing in the drawer says how to keep a favourite brush")
    b = find("Pencil. Hold", n)
    if b:
        p.count("hold Pencil")
        swipe(b.cx, b.cy, b.cx, b.cy, 1100)
        time.sleep(3)
        seen("brush held")
    p.done()


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        for w in sys.argv[1:]:
            WALKS[w]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
