"""The Lobby's and the Library's first five minutes on a fresh install, as an impatient artist, a toddler and a pro.

  python3 lobfirst.py <walk>   walks at the bottom. Needs adb, $OUT, $PKG. Touches are counted by jbfirst.py's Person.
"""
import os
import random
import sys
import time
import xml.etree.ElementTree as ET

import jbout as j

slow_ui = j.ui


def ui(tries=1):
    """The Lobby and the Library move all the time, so the system's reader often never answers: the app's own is the second try."""
    n = slow_ui(1)
    if n:
        return n
    j.sh("am broadcast -n %s/com.fadcam.debug.ViewTreeDumpReceiver --es out v.xml" % j.PKG)
    time.sleep(1)
    x = j.adb("exec-out", "run-as", j.PKG, "cat", "files/viewtree/v.xml", raw=True)
    out = []

    def walk(e, parents):
        for c in e.findall("node"):
            m = j.Node(c, parents)
            m.pkg = m.pkg or j.PKG
            if parents:
                parents[-1].kids.append(m)
            out.append(m)
            walk(c, parents + [m])
    try:
        walk(ET.fromstring(x), [])
    except ET.ParseError:
        pass
    return out


j.ui = ui       # before jbfirst takes its copy of it
from jbfirst import Person, fresh, seen, to_lobby                          # noqa: E402
from jbout import back, check, crashes, find, front, say, sh, shot, swipe, tap_xy   # noqa: E402

F = "/sdcard/Documents/JoyCreatorTest"
MAIN = "am start -n %s/com.fadcam.MainActivity" % j.PKG


def look(name):
    """seen(), and every word with its place, for reading afterwards."""
    n = seen(name)
    for m in n:
        if m.text or m.desc:
            print("   ", "tap" if m.click else "   ", m.b, m.text.replace("\n", " / ")[:80], "|", m.desc[:80])
    return n


def lobby():
    for _ in range(6):
        if "MainActivity" in front():
            return
        back()
    sh(MAIN)
    time.sleep(4)


def things():
    """What a person brings along: a film, a photo, a song and a page of notes, in the folder they chose."""
    a = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets")
    j.adb("push", a + "/edge_media/emu_clip.mp4", F + "/Beach day.mp4")
    j.adb("push", a + "/edge_media/emu_tune.mp3", F + "/Lullaby.mp3")
    j.adb("push", a + "/sprite_fx/sheet.png", F + "/Kitten.png")
    sh("printf '# Song ideas\\nrain on a tin roof\\n' > '%s/Song ideas.md'" % F)


def restart():
    sh("am force-stop " + j.PKG)
    sh("am start -n %s/com.fadcam.SplashActivity" % j.PKG)
    time.sleep(9)


def walk_recon():
    """The lobby on day one, and what is behind every door in it."""
    p = Person("stranger")
    fresh()
    to_lobby(p, look=True)
    p.goal("read the lobby")
    n = look("lobby on day one")
    doors = [m.words().split(" | ")[0][:40] for m in n if m.click and m.words()]
    swipe(540, 1700, 540, 500, 500)
    time.sleep(2)
    look("lobby scrolled")
    swipe(540, 500, 540, 1900, 500)
    time.sleep(2)
    say("INFO", "lobby doors: " + " / ".join(doors))
    for d in dict.fromkeys(doors):
        lobby()
        m = find(d)
        if not m:
            say("INFO", "door gone: " + d)
            continue
        tap_xy(m.cx, m.cy)
        time.sleep(5)
        look("door " + d)
        back()
        time.sleep(1)
    p.done()


def walk_library():
    """The Library empty, then with a film, a photo, a song and a note in it, and every control in its top part."""
    p = Person("stranger")
    fresh()
    to_lobby(p)
    p.goal("the Library, empty")
    p.tap("library", wait=5)
    look("library empty")
    things()
    restart()
    look("lobby with my things")
    p.tap("library", wait=7)
    n = look("library with my things")
    m = find("Beach day", n) or find("Kitten", n)
    if m:
        tap_xy(m.cx, m.cy)
        time.sleep(5)
        look("one tap on a thing")
        back()
        m = find("Beach day") or find("Kitten")
        if m:
            swipe(m.cx, m.cy, m.cx, m.cy, 1100)
            time.sleep(3)
            look("a thing held")
            back()
    for m in [k for k in ui() if k.click and k.words() and k.b[1] < 700]:
        tap_xy(m.cx, m.cy)
        time.sleep(3)
        look("library control " + m.words()[:40])
        back()
        time.sleep(1)
        if not find("Beach day") and not find("Kitten"):
            lobby()
            j.tap("library", wait=5)
    p.done()


def walk_toddler():
    """A small child taps everything in the Lobby, then in the Library; nothing the parent made may be gone."""
    p = Person("toddler")
    fresh()
    to_lobby(p)
    things()
    w, h, _ = j.pixels()
    for place in ("the lobby", "the Library"):
        p.goal("tap everything in " + place)
        lobby()
        if place == "the Library":
            j.tap("library", wait=5)
        before = sh("ls -R " + F)
        rnd = random.Random(7)
        for i in range(40):
            x, y = int(w * rnd.uniform(.02, .98)), int(h * rnd.uniform(.04, .97))
            p.at(x, y, "tap", wait=.5)
            f = front()
            if j.PKG not in f:
                say("DOUBT", "toddler: tap %d at %d,%d left the app for %s" % (i, x, y, f))
                shot("left")
                back()
                if j.PKG not in front():
                    sh(MAIN)
                    time.sleep(3)
            if i % 10 == 9:
                shot("%s after %d taps" % (place, i + 1))
        crashes("tapping everything in " + place)
        after = sh("ls -R " + F)
        gone = [x for x in before.split("\n") if x.strip() and "/" not in x and x not in after]
        check(not gone, "toddler: nothing in the folder is lost after tapping everything in %s %s" % (place, gone or ""))
    p.done()


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        for name in sys.argv[1:]:
            WALKS[name]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
