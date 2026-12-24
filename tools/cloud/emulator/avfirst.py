"""Avatar Studio's first five minutes on a fresh install, as the same three people as jbfirst.py.

  python3 avfirst.py <walk>      artist, toddler, pro. Needs adb, $OUT, $PKG. Counts touches and moments of doubt.

The room never stands still, so uiautomator never answers there: the app's own view dump (debug builds) is read instead.
"""
import math
import random
import re
import sys
import time
import xml.etree.ElementTree as ET

import jbfirst as f
import jbout as j
from jbout import back, changed, check, crashes, find, front, pixels, say, sh, shot, swipe, tap_xy

plain_ui = j.ui
ALL = ""                      # " --ez all true": every window, the one in front first (sheets and menus are windows of their own)


def ui(tries=4):
    if not room():               # only the room itself (and the lobby while it plays a character) keeps uiautomator waiting
        n = plain_ui(1)
        if n or j.PKG not in front():
            return n
    for _ in range(tries):
        sh('am broadcast -n "%s/com.fadcam.debug.ViewTreeDumpReceiver" --es out v.xml%s' % (j.PKG, ALL), 40)
        x = j.adb("exec-out", "run-as", j.PKG, "cat", "files/viewtree/v.xml", raw=True)
        sh("run-as %s rm -f files/viewtree/v.xml" % j.PKG)
        try:
            root = ET.fromstring(x)
        except ET.ParseError:
            time.sleep(3)
            continue
        out = []

        def walk(e, parents):
            for c in e.findall("node"):
                n = j.Node(c, parents)
                if parents:
                    parents[-1].kids.append(n)
                out.append(n)
                walk(c, parents + [n])
        if ALL:
            root[:] = list(reversed(root))
        walk(root, [])
        if out:
            return out
    return plain_ui()


j.ui = f.ui = ui
seen, Person = f.seen, f.Person


def room(): return "AvatarRoomActivity" in front()


def fresh():
    """As just installed, and with no character left in the folder by the walk before this one."""
    sh("rm -r /sdcard/Documents/JoyCreatorTest; mkdir -p /sdcard/Documents/JoyCreatorTest")
    f.fresh()


def until(words, limit=90):
    """Waits for words; returns the screen and how long it took (None: never)."""
    t = time.time()
    while time.time() - t < limit:
        n = ui()
        if find(words, n):
            return n, time.time() - t
        time.sleep(1)
    return ui(), None


def by_the_tab(p):
    """The lobby's Avatar room, the way someone who reads the names along the top goes in."""
    p.goal("lobby to a character that moves, by the room's name")
    if not p.tap("AVATAR", exact=True, wait=4):
        p.doubt("the lobby does not show the word Avatar")
    n = seen("the lobby's Avatar room")
    for w in ("Play", "Open", "Start one", "New character", "New"):
        if find(w, n, True):
            p.tap(w, n, True, wait=8)
            break
    if not room():
        w, h = j.size_now
        p.at(w / 2, h * .32, "the picture", wait=8)
    check(room(), "%s: the Avatar room opens (front: %s)" % (p.who, front()))
    n, took = until("Make one of your own", 60)
    check(took is not None, "%s: the three ways to start show on a first visit" % p.who)
    say("INFO", "%s: they show after %s s" % (p.who, None if took is None else int(took)))
    time.sleep(3)
    return seen("the room as it first opens")


def moving(what, fn):
    a = pixels()
    fn()
    time.sleep(1)
    say("INFO", "%s changed %.1f %% of the picture" % (what, 100 * changed(a, pixels())))


def drag_figure(p, ms=900):
    w, h = j.size_now
    p.count("drag")
    swipe(int(w * .5), int(h * .27), int(w * .72), int(h * .20), ms)


def walk_artist():
    p = Person("artist")
    fresh()
    f.to_lobby(p)
    p.goal("lobby to a character that moves, by the Character button")
    if p.tap("New character", wait=8) or p.tap("Character", exact=True, wait=8):
        n = seen("what the Character button opens")
        check(room(), "artist: the Character button opens the Avatar room (front: %s)" % front())
        if not find("Make one of your own", n) and not find("walk you through", n):
            p.doubt("the Character button opens the room with none of the three ways to start, and no walk-through")
        if find("walk you through", n):
            check(True, "artist: the Character button shows the ways to start")
        else:                            # back to the lobby, and in by the room's name
            for _ in range(4):
                if find("AVATAR", exact=True):
                    break
                back()
                time.sleep(2)
            by_the_tab(p)
    p.goal("a character of my own with Joybot")
    p.tap("walk you through", wait=4)
    n = seen("walk body")
    if not check(bool(find("First, a body", n)), "artist: Joybot asks for a body first"):
        return p.done()
    for name, ask in (("body", "First, a body"), ("face", "Now a face"), ("hair", "Its hair"), ("colours", "Last, its colours")):
        n = ui()
        if not find(ask, n):
            say("INFO", "artist: no question about %s" % name)
            continue
        cards = [c for c in n if "use this one" in c.desc and c.click]
        say("INFO", "%s: %d choices: %s" % (name, len(cards), ", ".join(c.desc.split(":")[0] for c in cards)))
        inside = [c for c in cards if c.cx < j.size_now[0] - 60]
        c = inside[min(2, len(inside) - 1)]
        p.count(c.desc.split(":")[0])
        t = time.time()
        tap_xy(c.cx, c.cy)
        time.sleep(1)
        while time.time() - t < 120:        # "Mixing the paint" stands in the question's place while he works
            n = ui()
            if not find(ask, n) and not find("Mixing the paint", n):
                break
            time.sleep(1)
        say("INFO", "%s: went on after %.0f s" % (name, time.time() - t))
        time.sleep(3)
        seen("after picking " + name)
    check(bool(find("Done. It already moves")), "artist: the walk-through ends by saying it moves")
    p.tap("Close", exact=True, wait=3)
    seen("my own character")
    p.goal("play with it")
    moving("a drag on the figure", lambda: drag_figure(p))
    seen("dragged")
    p.goal("take a pick back")
    n = ui()
    u = find("Undo:", n)
    say("INFO", "undo says: %s" % (u.desc if u else "nothing"))
    if u:
        moving("Undo", lambda: p.tap("Undo:", n, wait=5))
    seen("after undo")
    p.goal("record it")
    if p.tap("Record a pass", wait=2):
        seen("recording or counting in")
        time.sleep(4)
        drag_figure(p, 2500)
        time.sleep(1)
        n = ui()
        r = find("Record a pass", n)
        if r:                           # the same round button, a square while it records
            p.count("stop")
            tap_xy(r.cx, r.cy)
        time.sleep(4)
        n = seen("after recording")
        check(not find("Everything you do is kept", n), "artist: the second tap on the red button stops the recording")
    p.goal("share it")
    if not p.tap("Export:", wait=4):
        p.doubt("nothing in the room says Export or Share")
    shot("export at 4 s")
    time.sleep(20)
    n = plain_ui(1) or ui()             # the sheet is a window of its own, which the app's dump does not hold
    shot("export at 24 s")
    say("INFO", "export says: " + " / ".join(x.text for x in n if x.text)[:600])
    if p.tap("Share the picture", n, wait=8) or p.tap("Share", n, wait=8):
        seen("share sheet")
        check(not room(), "artist: Android's share sheet opens (front: %s)" % front())
        back()
    p.goal("get out, and find it again")
    for _ in range(5):
        if not room():
            break
        p.count("Back")
        back()
        n = seen("on the way out")
        if find("Save", n, True) and find("Leave", n):
            p.tap("Save", n, True, wait=4)
    time.sleep(3)
    seen("the lobby afterwards")
    p.done()


def rooms():
    """How many Avatar rooms are open, one on another."""
    return len(re.findall(r"\* Hist .*AvatarRoomActivity", sh("dumpsys activity activities")))


def walk_twice():
    """A small child's double tap on the lobby's Character button opens one room: on the first visit, and on a later one."""
    p = Person("double tap")
    fresh()
    f.to_lobby(p)
    for when in ("first visit", "later visit"):
        p.goal(when)
        n = find("New character")
        if not check(bool(n), "%s: the Character button is there" % when):
            return
        sh("input tap %d %d & input tap %d %d; wait" % (n.cx, n.cy, n.cx, n.cy))
        time.sleep(15)
        k = rooms()
        shot(when)
        check(k == 1, "%s: a double tap opens one Avatar room (open: %d)" % (when, k))
        for _ in range(8):
            if not room():
                break
            back()
            time.sleep(3)
        time.sleep(3)
    p.done()


def walk_twice_new():
    """The same double tap on New in the lobby's Avatar room."""
    p = Person("double tap on New")
    fresh()
    f.to_lobby(p)
    for when in ("New, first visit", "New, later visit"):
        p.goal(when)
        if when == "New, first visit":                  # (the lobby stays on it; its name again would open the room)
            p.tap("AVATAR", exact=True, wait=4)
        n = find("New", None, True)
        shot(when + " before")
        if not check(bool(n), "%s: the room's New is there" % when):
            return
        sh("input tap %d %d & input tap %d %d; wait" % (n.cx, n.cy, n.cx, n.cy))
        time.sleep(15)
        k = rooms()
        shot(when)
        check(k == 1, "%s: a double tap opens one Avatar room (open: %d)" % (when, k))
        for _ in range(8):
            if not room():
                break
            back()
            time.sleep(3)
        say("INFO", "%s: out of the room again: %s" % (when, front()))
        sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
        time.sleep(6)
    p.done()


def walk_toddler():
    p = Person("toddler")
    fresh()
    f.to_lobby(p)
    n = by_the_tab(p)
    p.goal("play")
    p.tap("Play with", n, wait=4)
    seen("playing")
    if not check(f.fingers_ready(), "the touch screen can be driven with several fingers"):
        return
    w, h = j.size_now
    moving("a finger swirl", lambda: f.fingers(
        [{0: (w * (.5 + .25 * math.sin(t / 9)), h * (.28 + .12 * math.cos(t / 9)), .5)} for t in range(90)]))
    seen("swirled")
    p.goal("the whole hand")
    hand = [(.30, .32), (.40, .25), (.52, .22), (.64, .25), (.74, .32)]
    for k in range(2):
        f.fingers([{i: (w * (x + .15 * math.sin(t / 14 + k)), h * (y + .1 * math.cos(t / 11 + k)), .5)
                    for i, (x, y) in enumerate(hand)} for t in range(80)])
        time.sleep(1)
        seen("whole hand %d" % (k + 1))
    p.goal("tap everything")
    rnd = random.Random(4)
    left = 0
    for i in range(40):
        x, y = int(w * rnd.uniform(.01, .99)), int(h * rnd.uniform(.02, .96))
        p.at(x, y, "tap", wait=.4)
        if not room():
            left += 1
            say("DOUBT", "toddler: tap %d at %d,%d left the Avatar room for %s" % (i, x, y, front()))
            shot("left")
            back()
            time.sleep(2)
            if not room():
                sh('am start -n "%s/com.fadcam.ui.RoomDoorActivity" -e room avatar' % j.PKG)
                time.sleep(8)
    crashes("tapping everything")
    say("INFO", "toddler: %d of 40 taps left the room" % left)
    seen("after tapping everything")
    p.done()


def walk_pro():
    p = Person("pro")
    fresh()
    f.to_lobby(p)
    n = by_the_tab(p)
    p.goal("bring my own art")
    p.tap("Bring pictures", n, wait=4)
    seen("bring pictures")
    back()
    for stage in ("Set up", "Arrange", "Motion", "Perform"):
        p.goal("look at " + stage)
        p.tap(stage, exact=True, wait=5)
        seen(stage)
    p.goal("the menu")
    p.tap("Menu:", wait=4)
    seen("menu")
    back()
    p.goal("ask Joybot")
    p.tap("Joybot:", wait=4)
    seen("joybot")
    back()
    check(room(), "pro: Back closes what was open and the room stays (front: %s)" % front())
    p.done()


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        WALKS[sys.argv[1]]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
