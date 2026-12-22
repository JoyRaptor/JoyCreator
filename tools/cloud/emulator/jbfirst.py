"""JoyBrush's first five minutes on a fresh install, as three people: an impatient artist, a toddler, a pro.

  python3 jbfirst.py <walk>      walks: see WALKS at the bottom. Needs adb, $OUT, $PKG. Uses jbout.py's helpers.

Every touch a person makes goes through Person.tap/draw/hold, which counts it; doubt() writes down a moment where the
screen does not say what to do next. Totals per goal go to $OUT/result.txt as "TOUCHES <who> <goal>: n".
"""
import re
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
    sh("logcat -c")
    time.sleep(2)
    act = sh("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + j.PKG).strip().split("\n")[-1]
    sh("am start -W -n " + act)
    time.sleep(8)


def to_lobby(p, look=False):
    p.goal("open the app to the lobby")
    for i in range(12):
        if "com.fadcam.MainActivity" in front():
            break
        nodes = seen("intro %d" % (i + 1)) if look else ui()
        for w in ("Start creating", "Continue", "Next", "Not now", "Skip", "Got it", "Allow"):
            if find(w, nodes) and p.tap(w, nodes, wait=3):
                break
        else:
            swipe(900, 1200, 150, 1200, 300)
            p.count("swipe")
            time.sleep(3)
    time.sleep(3)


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
