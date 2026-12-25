"""The app for someone who sees, hears or moves differently: room by room, what a screen reader is told, words cut off at
the biggest text, and buttons too small for a shaky hand.

  python3 access.py <walk> [font] [small]     walks: rooms, first, labs, sprite, music, title, capture, studio_tools, studio_drawers, joybrush.
                                      font: Android's text size, 1.0 (usual) or 2.0 (the biggest; the default).
                                      small: a small phone with Android's largest display size as well, 320 x 569 dp.
                                      cards:<room>,<room>  those rooms and what their first buttons open.
                                      lang=de, lang=en-XA (every word longer) or lang=ar-XB (right to left): the last two are
                                      Android's made-up languages, only in a build with isPseudoLocalesEnabled (ACC-1).

Every picture gets the app's own access dump beside it (access/NNN_name.xml, ViewTreeDump with "access"). access_faults.py
reads those afterwards, on any computer. Animations are off throughout, as run.sh sets it. Emulator only.
"""
import os
import sys
import time

import jbout as j

DIR = j.OUT + "/access"
os.makedirs(DIR, exist_ok=True)
plain_shot = j.shot


def catch(picture):
    """The app's own words for the screen just pictured."""
    j.sh("am broadcast -n %s/com.fadcam.debug.ViewTreeDumpReceiver --es out a.xml --ez all true --ez access true" % j.PKG)
    x = j.adb("exec-out", "run-as", j.PKG, "cat", "files/viewtree/a.xml", raw=True)
    name = os.path.splitext(os.path.basename(picture))[0]
    if b"<node" in x and j.PKG in j.front():
        open("%s/%s.xml" % (DIR, name), "wb").write(x)
    else:
        print("no access dump for " + name)


def shot(name):
    p = plain_shot(name)
    catch(p)
    return p


j.shot = shot                       # before the walks take their copy of it
from jbout import say, sh           # noqa: E402

DOOR = "am start -W -n %s/com.fadcam.ui.RoomDoorActivity -e room " % j.PKG


def font(size):
    sh("settings put system font_scale %s" % size)
    time.sleep(3)


def quick():
    """The app's own list of controls: it answers while things move."""
    import lobfirst
    return lobfirst.ui()


def press(words, wait=3.0, exact=False, must=True):
    n = j.find(words, quick(), exact)
    if not n or n.b[2] <= n.b[0]:
        if must:
            say("LOOK", "no '%s' on the screen" % words)
        return False
    j.tap_xy(n.cx, n.cy)
    time.sleep(wait)
    return True


def clear_notes():
    for _ in range(3):
        if not any(press(w, 1.5, True, False) for w in ("Got it", "Not now", "Skip", "Maybe later", "Later")):
            return


def small_phone(half=False):
    """The least room Android gives an app: a 360 dp phone on its largest display size is 320 dp wide."""
    import lobfirst
    w, h, d = (540, 960, 270) if half else (1080, 1920, 540)
    sh("wm size %dx%d; wm density %d" % (w, h, d))
    time.sleep(4)
    j.size_now, j.DENSITY = (w, h), d / 160.
    lobfirst.W, lobfirst.H = w, h
    open(DIR + "/dpwide.txt", "w").write("320")         # access_faults.py measures by it


LEAVE = "back|close|undo|redo|delete|remove|erase|sign|uninstall"


def cards(name, door=None, most=9, wait=8):
    """The room, all of it, then each of its first buttons pressed, pictured and left with Back."""
    import re
    room(name, door, wait)
    if most and any("Scroll" in n.cls or "Recycler" in n.cls for n in quick()):
        room(name, door, wait, 0)                       # from the top again
    home, met = j.front(), set()

    def look():
        return [(m.text, m.b) for m in quick()]
    while len(met) < most:
        now = quick()
        todo = [n for n in now if n.click and n.words() and n.words() not in met and not re.search(LEAVE, n.words(), re.I)
                and 0 < n.cx < j.size_now[0] and 0 < n.cy < j.size_now[1] and n.b[3] - n.b[1] < j.size_now[1] * .6]
        if not todo:
            return
        n = todo[0]
        met.add(n.words())
        before = [(m.text, m.b) for m in now]
        j.tap_xy(n.cx, n.cy)
        time.sleep(3)
        if look() == before and j.front() == home:
            continue
        j.crashes(name + " " + n.words()[:30])
        shot("%s to %s" % (name, re.sub("[^A-Za-z0-9 ]+", " ", n.words())[:28].strip()))
        for _ in range(2):
            if j.PKG not in j.front() or (j.front() == home and look() == before):
                break
            j.back()
            time.sleep(1)
        if j.front() != home or look() != before:
            room(name, door, wait, 0)


def pages(name, most):
    """The screen, and what is further down it."""
    j.crashes(name)
    shot(name)
    for k in range(most):
        before = quick()
        if not any("Scroll" in n.cls or "Recycler" in n.cls for n in before):
            return
        w, h = j.size_now
        j.swipe(w // 2, h * 3 // 4, w // 2, h // 3, 500)
        time.sleep(1.5)
        if [(n.text, n.b) for n in quick()] == [(n.text, n.b) for n in before]:
            return
        shot("%s down %d" % (name, k + 1))


def room(name, door=None, wait=8, most=3):
    sh("am force-stop " + j.PKG)
    time.sleep(1.5)
    sh(DOOR + (door or name))
    time.sleep(wait)
    if name != "whatsnew":
        clear_notes()
    pages(name, most)


def rooms():
    for r in ("lobby", "library", "settings", "projects", "supplies", "packs", "trash", "remote", "detect", "storyboard",
              "joybot-chat", "whatsnew", "avatar"):
        room(r, most=0 if r == "lobby" else 3)
    room("joybrush size", "joybrush-new-size")


def doors():
    """Every room once, as it first stands: for looking at a language."""
    for r in ("lobby", "library", "settings", "supplies", "packs", "storyboard", "joybot-chat", "capture", "spritelab", "avatar"):
        room(r, most=1 if r in ("settings", "library") else 0)
    room("joybrush size", "joybrush-new-size")
    labs()


def labs():
    """The rooms drawn by the graphics chip: slow on an emulator."""
    for r in ("textlab", "vislab"):
        room(r, wait=20, most=0)
        # their sliders: with the picture held still, or the emulator's drawing driver stops the walk
        if r == "vislab":
            press("Pause", 4)
        if press("Adjust this look" if r == "textlab" else "Edit", 10):
            pages(r + " sliders", 3)


def first():
    """A new person's first screens, from a wiped app, every page to the lobby and its first words."""
    import jbfirst as f
    p = f.Person("reader")
    f.fresh()
    f.to_lobby(p, look=True)
    f.seen("the lobby the first time")


def main_job(module, walk):
    """A room's main job as its own walk does it (spfirst, mtfirst), each step with what a screen reader is told."""
    import importlib
    import jbfirst
    m = importlib.import_module(module)
    find = j.find

    def seen_on_screen(words, nodes=None, exact=False):
        """With big text a room's name is often half past the edge: only what shows counts, and that is where to press."""
        w, h = getattr(j, "size_now", None) or (1080, 2220)
        shown = []
        for n in (nodes if nodes is not None else j.ui()):
            a, b = max(0, n.b[0]), min(w, n.b[2])
            if 0 < n.cy < h and (b - a > w // 12 or 0 < n.cx < w):
                if b > a:
                    n.b = (a, n.b[1], b, n.b[3])
                shown.append(n)
        return find(words, shown, exact)
    m.find = jbfirst.find = seen_on_screen
    getattr(m, "walk_" + walk)()


def capture():
    for p in ("CAMERA", "RECORD_AUDIO", "POST_NOTIFICATIONS", "WRITE_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE", "READ_MEDIA_VIDEO"):
        sh("pm grant %s android.permission.%s" % (j.PKG, p))
    room("capture", most=0)
    if press("Start recording", 7):
        shot("camera recording")
        if press("Pause", 4):
            shot("camera paused")
            press("Resume", 3)
        press("Stop", 6)
        shot("camera after a take")
    for words, name in (("Record the screen", "screen"), ("Record sound only", "sound")):
        if press(words, 4):
            shot(name)
    n = [m for m in quick() if "Record" in (m.text, m.desc)]
    for name in ("sound recording", "sound paused") if n else ():
        j.tap_xy(n[0].cx, n[0].cy)
        time.sleep(4)
        shot(name)


def studio(what, size):
    import stwide
    real = stwide.sh
    stwide.sh = lambda c, *a: real(c.replace("font_scale 1.3", "font_scale " + size), *a)     # stwide's own "big" is 1.3
    if what == "filter":                                    # the long walk's swipes often pass it by: go there alone, in short ones
        what, stwide.TOOLS, drag = "tools", ["tool_filter"], stwide.drag
        stwide.drag = lambda x0, y0, x1, y1, ms: drag(x0, y0, x0 + (x1 - x0) * .5, y1, 900)
    sys.argv = ["stwide.py", what, "up", "big"]
    stwide.main()


def main():
    what, size = sys.argv[1], (sys.argv + ["2.0"])[2]
    sh("logcat -G 8M")
    say("INFO", "access walk %s, text size %s" % (what, size))
    font(size)
    small = "small" in sys.argv[3:]
    lang = next((a[5:] for a in sys.argv[3:] if a.startswith("lang=")), "")
    if lang:
        say("INFO", "language: " + sh("cmd locale set-app-locales %s --user 0 --locales %s; cmd locale get-app-locales %s --user 0" % (j.PKG, lang, j.PKG)))
    if small:
        small_phone(what == "labs")
    try:
        if what.startswith("cards:"):
            for r in what[6:].split(","):
                cards(r)
        elif what.startswith("studio_"):
            studio(what[7:], size)
        else:
            {"rooms": rooms, "doors": doors, "first": first, "labs": labs, "capture": capture, "joybrush": j.walk_crawl,
             "sprite": lambda: main_job("spfirst", "pro"), "music": lambda: main_job("mtfirst", "music_pro"),
             "title": lambda: main_job("mtfirst", "title_pro")}[what]()
    finally:
        font("1.0")
        if lang:
            sh("cmd locale set-app-locales %s --user 0 --locales ''" % j.PKG)
        if small:
            sh("wm size 1080x2220; wm density 315")
    j.finish()


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
