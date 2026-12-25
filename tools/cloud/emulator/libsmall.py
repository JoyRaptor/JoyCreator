"""The first run, the lobby, the Library and what opens from it on the least room Android gives an app (LIB-SMALL, 12-24).

  python3 libsmall.py <variant>    tiny: 320 x 569 dp, text at 2.0    tinyside: the same, sideways    side: the usual phone, sideways, usual text

Every button a person needs has to be on the screen or be reached by scrolling. Pictures and access/*.xml for
access_faults.py <folder> cut reach small. Emulator only: it wipes the app.
"""
import sys
import time

import access as a
import libhunt as h
import libmess as m
import lobfirst as lf
import jbout as j

F, sh, say, check, find, tap_xy = m.F, m.sh, m.say, m.check, m.find, m.tap_xy
VARIANT = sys.argv[1]
SMALL, SIDE, TEXT = "tiny" in VARIANT, "side" in VARIANT, "2.0" if "tiny" in VARIANT else "1.0"
plain = a.shot


def face():
    """Sideways again if the app's fresh start put the screen upright (the emulator does; a hand does not)."""
    if SIDE and j.size()[0] < j.size()[1]:
        sh("settings put system user_rotation 0")
        time.sleep(1.5)
        j.turn(1)
    j.size_now = j.size()       # a card over another app keeps that app's way up


def behind():
    """Something that turns with the phone, behind a card: over the launcher, which stays upright, a card is never seen sideways."""
    if SIDE:
        sh("am start -a android.settings.SETTINGS")
        time.sleep(3)
        face()


def shots(name):
    face()
    return plain(name)


a.shot = shots


def room():
    """The phone as this variant has it."""
    a.font(TEXT)
    if SMALL:
        a.small_phone()
    j.turn(1 if SIDE else 0)
    lf.W, lf.H = j.size_now
    say("INFO", "%s: %s, text %s" % (VARIANT, j.size_now, TEXT))


def usual():
    j.turn(0)
    a.font("1.0")
    if SMALL:
        sh("wm size 1080x2220; wm density 315")
        time.sleep(4)
    j.size_now, j.DENSITY = (1080, 2220), 315 / 160.
    lf.W, lf.H = 1080, 2220


def on_screen(n):
    w, hh = j.size_now
    return n.b[2] - n.b[0] > 8 and n.b[3] - n.b[1] > 8 and n.b[0] >= -2 and n.b[2] <= w + 2 and n.cy > 0 and n.b[3] <= hh + 2


def reach(what, *words):
    """The button with one of these words: on the screen, or there after scrolling as a person would. Its node, or None (a FAIL)."""
    face()
    w, hh = j.size_now
    for i in range(16):
        w, hh = j.size_now = j.size()
        ns = m.ui()
        for x in words:
            n = find(x.strip("="), ns, x[0] == "=")
            if n and on_screen(n):
                check(True, "%s: '%s' can be reached%s" % (what, x.strip("="), " (%d scrolls)" % i if i else ""))
                return n
        if i < 15:
            j.swipe(w // 2, int(hh * (.6 if SIDE else .72)), w // 2, int(hh * (.25 if SIDE else .32)), 500)
            time.sleep(1)
    shots(what + " not reached")
    check(False, "%s: none of %s can be reached; on the screen: %s" % (what, words, h.words()[:260]))
    return None


def press(what, *words):
    n = reach(what, *words)
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(3.5)
    return bool(n)


def library():
    m.make()
    for i in range(1, 7):
        h.photo("/tmp/small/Clips/Beach %d.jpg" % i, i)
    h.photo("/tmp/small/Clips/A very long name for a holiday film that nobody would ever type.jpg", 9)
    sh("mkdir -p %s/Trip; echo x > %s/Trip/there.txt" % (F, F))
    j.adb("push", "/tmp/small/.", F + "/", timeout=120)
    m.door("")
    time.sleep(2)
    a.pages("library", 2)
    reach("library", "Search")
    m.shut()
    m.door("Beach 1", sheet=True)
    shots("a thing's sheet")
    for w in ("=Rename", "=Move", "=Share", "Move to Trash"):
        reach("sheet", w)
    m.shut()
    m.door("Beach 1", sheet=True)
    if press("sheet to rename", "=Rename"):
        shots("rename")
        reach("rename", "=Save", "=Rename", "=OK", "=Done")
        sh("input keyevent 111")
    m.shut()
    m.door("Beach 2", sheet=True)
    if press("sheet to move", "=Move"):
        shots("move")
        reach("move", "Trip")
    m.shut()
    m.door("Beach 3", sheet=True)
    if press("sheet to Trash", "Move to Trash"):
        n = find("Tap again")
        if n:
            tap_xy(n.cx, n.cy)
        time.sleep(1.5)
        shots("moved to Trash")
        reach("after Trash", "Undo")
    m.shut()
    m.door("")
    if press("library", "Choose several"):
        n = find("Beach 5")
        if n:
            tap_xy(n.cx, n.cy)
        time.sleep(1.5)
        shots("choosing")
        for w in ("Select all", "=Trash"):
            reach("choosing", w)
    h.trash_screen()
    shots("trash")
    n = reach("trash", "Beach 3")
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(2)
        shots("trash chosen")
        reach("trash chosen", "Put back", "Restore")
    m.alive("the Library")


def share():
    for i in range(12):
        h.photo("/tmp/smallshare/A holiday picture with a long name %02d.jpg" % i, i + 20)
    h.push("/tmp/smallshare")
    behind()
    h.share(13, "Gone from the app.jpg")
    h.sees(r"[Ss]aved in|Couldn't save", 60)
    shots("shared in")
    reach("share-in", "Start a project")
    reach("share-in", "=Done")
    m.alive("a share-in")


def rest():
    for name, act in (("space", "SpaceActivity"), ("backup", "BackupActivity"), ("folder", "JoyFolderSetupActivity")):
        m.shut()
        behind()
        sh("am start -n %s/com.fadcam.joyfolder.studio.%s" % (j.PKG, act))
        time.sleep(6)
        a.pages(name, 3)
        m.alive(name)


def first_run():
    """As just installed, a button at a time: every step's way on is on the screen or a scroll away."""
    h.sh("am force-stop %s; pm clear %s; pm enable com.android.documentsui; pm enable com.google.android.documentsui" % (j.PKG, j.PKG))
    time.sleep(2)
    act = sh("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + j.PKG).strip().split("\n")[-1]
    sh("am start -W -n " + act)
    time.sleep(9)
    face()
    last = None
    for step in range(1, 12):
        if "MainActivity" in j.front() or j.PKG not in j.front():
            break
        shots("first run %d" % step)
        n = reach("first run %d" % step, "Start creating", "Let me in", "Make my Joy Creator folder", "Continue", "Not now", "Skip", "Got it")
        if not n:
            return
        now = (n.text or n.desc, j.front())
        if now == last:
            check(False, "first run %d: '%s' does nothing" % (step, now[0]))
            return
        last = now
        tap_xy(n.cx, n.cy)
        time.sleep(5)
    say("INFO", "first run: in front after the steps: " + j.front())
    check("documentsui" in j.front() or "MainActivity" in j.front(), "first run: the steps lead to the folder picker or the lobby")
    shots("first run ends")
    m.alive("the first run")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        m.start(VARIANT)
        room()
        sh("am force-stop %s; am start -n %s/com.fadcam.MainActivity" % (j.PKG, j.PKG))
        time.sleep(9)
        a.pages("lobby", 2)
        check(bool(find("Start one")) or not find("Start new project"), "lobby: scrolling on it opens nothing")
        reach("lobby", "Open the library")
        for part in (library, share, rest, first_run):
            try:
                part()
            except Exception as e:
                import traceback
                traceback.print_exc()
                say("FAIL", "the walk itself stopped in %s: %r" % (part.__name__, e))
                shots("walk stopped")
    finally:
        usual()
    j.finish()
