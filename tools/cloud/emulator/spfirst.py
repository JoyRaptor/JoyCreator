"""Sprite Lab's first five minutes on a fresh install, as the same people as jbfirst.py and avfirst.py.

  python3 spfirst.py <walk>      artist (a GIF), pro (a plain sheet, no grid in its name), toddler. Needs adb, $OUT, $PKG.

The goal of each: the lobby, a picture of their own in, it moves, it is sent out, it is in Studio. Counts touches and doubts.
"""
import os
import random
import sys
import time

import avfirst as av
import jbfirst as f
import jbout as j
from jbout import back, changed, check, crashes, find, front, pixels, say, sh, shot, swipe, tap_xy

HERE = os.path.dirname(os.path.abspath(__file__)) + "/assets/sprite_first/"


def lab(): return "SpriteSheetEditorActivity" in front()
def studio(): return "FaditorEditorActivity" in front()
def picker(): return "documentsui" in front() or "photopicker" in front() or "PhotoPicker" in front()


# a playing sprite keeps uiautomator waiting, as the Avatar room does: the app's own dump is read there
av.room = lab
ui = av.ui
seen, Person = f.seen, f.Person


def fresh():
    sh("rm -r /sdcard/Documents/JoyCreatorTest; mkdir -p /sdcard/Documents/JoyCreatorTest /sdcard/Download")
    for n in ("hopper.png", "hopping.gif"):
        j.adb("push", HERE + n, "/sdcard/Download/" + n)
        sh('content call --uri content://media --method scan_volume --arg external_primary; '
           'am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/' + n)
    f.fresh()


def to_picker(p):
    """The lobby's Sprite Lab, the way someone who reads the names along the top goes in, until a picture can be picked."""
    p.goal("lobby to picking a picture")
    n = ui()
    for _ in range(4):
        if find("SPRITE LAB", n, True):
            break
        swipe(900, 260, 200, 260, 250)
        p.count("swipe the names")
        time.sleep(2)
        n = ui()
    if not p.tap("SPRITE LAB", n, True, wait=4):
        p.doubt("the lobby does not show the words Sprite Lab")
    n = seen("the lobby's Sprite Lab")
    for w in ("Pick a picture", "Start one", "New", "Open"):
        if find(w, n, True):
            p.tap(w, n, True, wait=7)
            break
    for k in range(6):
        if picker() or lab():
            break
        n = seen("on the way to a picture %d" % (k + 1))
        p.doubt("Sprite Lab was asked for and this came: %s" % front())
        for w in ("New sheet", "New sprite sheet", "+ Sheet", "Sprites", "New project", "Create", "Blank", "Blank canvas", "Start", "New"):
            if find(w, n, True):
                p.tap(w, n, True, wait=7)
                break
        else:
            p.doubt("nothing on this screen leads to a sheet")
            break
    ok = picker() or lab()
    check(ok, "%s: a picture can be picked (front: %s)" % (p.who, front()))
    return ok


def pick(p, name):
    p.goal("pick " + name)
    for k in range(5):
        if not picker():
            break
        n = j.ui()
        if k == 0:
            shot("the picker")
        hit = find(name, [x for x in n if not x.desc.startswith("Preview")])    # not Android's own "Preview the file" button
        if hit:
            p.count(name)
            tap_xy(hit.cx, hit.cy)
            time.sleep(6)
            break
        if find("Show roots", n):
            p.tap("Show roots", n, wait=3)
            p.tap("Downloads", wait=4)
            continue
        time.sleep(2)
    time.sleep(3)
    check(lab(), "%s: Sprite Lab is open on the picture (front: %s)" % (p.who, front()))
    return seen("the picture has landed")


def shows_moving(box=None, waits=(0.25, 0.4, 0.55, 0.3)):
    """How much of the screen changes by itself: the biggest of a few tries, so two pictures of one frame do not lie."""
    a, best = pixels(), 0
    for w in waits:
        time.sleep(w)
        b = pixels()
        best = max(best, 100 * changed(a, b, box or (0, int(b[1] * .1), b[0], int(b[1] * .97))))
    return best


def make_it_move(p):
    """The roll, played: what a stranger reads on the way."""
    p.goal("it moves")
    m = shows_moving()
    say("INFO", "%s: moving by itself as it opens: %.2f %%" % (p.who, m))
    if m > .2:
        check(True, "%s: it moves as it opens" % p.who)
        return True
    p.doubt("the picture is in, and nothing moves")
    for w in ("Play", "Play all"):
        n = ui()
        if not find(w, n, True):
            continue
        p.tap(w, n, True, wait=2)
        m = shows_moving()
        seen("after " + w)
        say("INFO", "%s: after %s: %.2f %%" % (p.who, w, m))
        if m > .2:
            check(True, "%s: it moves" % p.who)
            return True
    check(False, "%s: it moves" % p.who)
    return False


def send_out(p):
    p.goal("send it out")
    n = ui()
    for w in ("Share", "Send as GIF", "Export"):
        if find(w, n):
            p.tap(w, n, wait=5)
            break
    else:
        p.doubt("nothing in view says Share, Send or Export")
        for w in ("Out \u2014", "Clips \u2014"):
            if find(w, n, True) or find(w, n):
                p.tap(w, n, wait=3)
                n = seen("after " + w)
                break
    n = seen("sending 1")
    if not sharing():
        for w in ("Send as GIF", "GIF", "Send as GIF"):
            n = ui()
            if find(w, n, True):
                p.tap(w, n, True, wait=7)
                seen("sending, after " + w)
            if sharing():
                break
    check(sharing(), "%s: Android's share sheet opens (front: %s)" % (p.who, front()))
    if sharing():
        shot("the share sheet")
        back()
        time.sleep(2)


def sharing():
    t = front()
    return "hooser" in t or "Resolver" in t or "intentresolver" in t


def into_studio(p):
    p.goal("use it in Studio")
    n = ui()
    for w in ("Use in Studio", "Send to Studio", "Open in Studio", "Studio"):
        if find(w, n):
            p.tap(w, n, wait=10)
            break
    else:
        p.doubt("nothing in Sprite Lab says Studio")
        if p.tap("Out \u2014", n, wait=3):
            n = seen("looking for Studio in Out")
            if find("Studio", n):
                p.tap("Studio", n, wait=10)
    if not studio():
        for _ in range(4):
            if not lab() and not studio():
                break
            back()
            p.count("Back")
            time.sleep(3)
            if studio():
                break
    n = seen("where that led")
    check(studio(), "%s: Studio is open (front: %s)" % (p.who, front()))
    if studio():
        time.sleep(4)
        shot("Studio with the sprite")
        say("INFO", "%s: Studio moving by itself: %.2f %%" % (p.who, shows_moving(waits=(.4, .4))))
        n = ui()
        if p.tap("Play", n, wait=1):
            say("INFO", "%s: Studio played, the picture changes %.2f %%" % (p.who, shows_moving()))
            shot("Studio playing")


def journey(who, name):
    p = Person(who)
    fresh()
    f.to_lobby(p)
    if to_picker(p):
        n = pick(p, name)
        if lab():
            if who == "pro":
                p.goal("the grid")
                cols, rows = find("cols", n), find("rows", n)
                say("INFO", "pro: the grid it opened with: %s, %s" % (cols and cols.words(), rows and rows.words()))
            make_it_move(p)
            send_out(p)
            into_studio(p)
    p.done()
    crashes(who)


def walk_artist(): journey("artist", "hopping.gif")
def walk_pro(): journey("pro", "hopper.png")


def walk_toddler():
    p = Person("toddler")
    fresh()
    f.to_lobby(p)
    if not to_picker(p):
        return
    pick(p, "hopping.gif")
    p.goal("mash")
    w, h = j.size_now
    random.seed(5)
    for k in range(45):
        x, y = random.randint(20, w - 20), random.randint(int(h * .06), int(h * .93))
        if k % 6 == 5:
            swipe(x, y, random.randint(20, w - 20), random.randint(int(h * .1), int(h * .9)), 220)
        else:
            tap_xy(x, y)
        if k % 9 == 8:
            time.sleep(1)
            shot("mash %d" % k)
            if crashes("mash %d" % k):
                return
            if j.PKG not in front():
                say("INFO", "toddler: out of the app after %d touches: %s" % (k + 1, front()))
                back()
                time.sleep(2)
    seen("after the mashing")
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
