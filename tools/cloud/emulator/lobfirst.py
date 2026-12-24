"""The Lobby's and the Library's first five minutes on a fresh install, as an impatient artist, a pro and a toddler.

  python3 lobfirst.py <walk>   walks at the bottom. Needs adb, $OUT, $PKG. Touches are counted by jbfirst.py's Person.
"""
import os
import random
import sys
import time
import xml.etree.ElementTree as ET

import jbout as j

slow_ui = j.ui
W, H = 1080, 2220


def on_top(nodes):
    """Only what a finger can reach: the lobby stays laid out under the Library, which covers it whole."""
    nodes = [n for n in nodes if n.b[0] < W - 8 and n.b[2] > 8 and n.b[1] < H and n.b[3] > 0]      # the intro's next pages wait beside this one
    cut = 0
    for i, n in enumerate(nodes):
        if n.click and n.parents and n.b[2] - n.b[0] >= W * .98 and n.b[3] - n.b[1] >= H * .9:
            cut = i
    return nodes[cut:]


def app_ui():
    """The app's own list of its front window (a sheet or a menu is a window). Quick, and it never waits for things to stop moving."""
    j.sh("am broadcast -n %s/com.fadcam.debug.ViewTreeDumpReceiver --es out v.xml --ez all true" % j.PKG)
    x = j.adb("exec-out", "run-as", j.PKG, "cat", "files/viewtree/v.xml", raw=True)
    try:
        roots = ET.fromstring(x).findall("node")
    except ET.ParseError:
        return []
    out = []

    def walk(e, parents):
        m = j.Node(e, parents)
        m.pkg = j.PKG
        if parents:
            parents[-1].kids.append(m)
        out.append(m)
        for c in e.findall("node"):
            walk(c, parents + [m])
    for r in reversed(roots):       # the front window that says anything
        out.clear()
        walk(r, [])
        if any(n.text or n.desc for n in out):
            return on_top(out)
    return []


def ui(tries=1):
    return (app_ui() if j.PKG in j.front() else []) or slow_ui(tries)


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
    """To the lobby itself, whatever is in front."""
    for _ in range(6):
        if "MainActivity" in front():
            n = ui()
            if find("Open the library", n):
                return n
        back()
        if j.PKG not in front():
            break
    sh(MAIN)
    time.sleep(4)
    return ui()


def library():
    lobby()
    j.tap("Open the library", wait=4)
    return ui()


def things():
    """What a person brings along: a film, a photo, a song and a page of notes, in the folder they chose."""
    a = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets")
    j.adb("push", a + "/edge_media/emu_clip.mp4", F + "/Beach day.mp4")
    j.adb("push", a + "/edge_media/emu_tune.mp3", F + "/Lullaby.mp3")
    j.adb("push", a + "/sprite_fx/sheet.png", F + "/Kitten.png")
    sh("printf '# Song ideas\\nrain on a tin roof\\n' > '%s/Song ideas.md'; cd %s; touch *.*" % (F, F))


def restart():
    sh("am force-stop " + j.PKG)
    sh("am start -n %s/com.fadcam.SplashActivity" % j.PKG)
    time.sleep(9)


def goal(p, name, *steps, wait=4):
    """What a person would do, a tap at a time. A step is a label, or several to try; "=x" is the whole label, "hold:x" presses and holds."""
    p.goal(name)
    for s in steps:
        opts, n = s if isinstance(s, tuple) else (s,), ui()
        for o in opts:
            held = o.startswith("hold:")
            word = (o[5:] if held else o)
            m = find(word.lstrip("="), n, word[0] == "=")
            if m:
                break
        else:
            p.doubt("no '%s' to be seen" % "' or '".join(opts))
            look(name + " stuck")
            p.done()
            return False
        p.count(("hold " if held else "") + word.lstrip("="))
        if held:
            swipe(m.cx, m.cy, m.cx, m.cy, 1100)
        else:
            tap_xy(m.cx, m.cy)
        time.sleep(wait)
    p.done()
    return True


def walk_artist():
    """Wants to make something, now; then to find it again; then to bring a picture in."""
    p = Person("artist")
    fresh()
    to_lobby(p)
    look("lobby on day one")
    for name, chip in (("a drawing", "Start a new drawing"), ("a character", "Make a new character"),
                       ("a music visual", "Make a new music visual"), ("a video", "Start a new project"),
                       ("a recording", "Start a new recording")):
        lobby()
        goal(p, "start " + name, chip, wait=7)
        look("new " + name)
        if name == "a drawing":         # one nobody touched isn't kept (walk_blank)
            j.stroke(.2, .4, .8, .6)
            time.sleep(2)
        print("in front:", front())
    lobby()
    look("lobby after looking into every room")
    goal(p, "back to the drawing", "Drawing 1", wait=6)
    check(j.in_jb(), "artist: the drawing opens again from the lobby (front: %s)" % front())
    things()
    lobby()
    goal(p, "bring a picture in", "Import a file", wait=5)
    look("import a file")
    if j.PKG not in front():
        for w in ("JoyCreatorTest", "Kitten"):
            n = find(w)
            if n:
                tap_xy(n.cx, n.cy)
                time.sleep(4)
        look("import picked")
    for room in ("SPRITE LAB", "AVATAR", "MUSICSCAPE", "CAPTURE", "JOYBRUSH", "STUDIO"):
        if j.tap(room, lobby(), wait=3):
            look("lobby at " + room)


def walk_blank():
    """A new drawing is kept once anything was done to it, undone or not; one nobody touched isn't."""
    p = Person("blank")
    fresh()
    to_lobby(p)

    def new(name, then):
        goal(p, "a drawing: " + name, "Start a new drawing", wait=8)
        if not check(j.in_jb(), "blank: %s: JoyBrush opens (front: %s)" % (name, front())):
            return []
        then()
        back()
        time.sleep(5)
        lobby()
        return look("lobby after " + name)
    n = new("nothing done", lambda: None)
    check(not find("Drawing 1", n), "blank: left untouched, it isn't in the lobby")
    look("library") if j.tap("Open the library", wait=4) else None
    check(not find("Drawing 1"), "blank: nor in the Library")

    def undone():
        got = 100 * j.ink_from(lambda: j.stroke(.2, .4, .8, .6), wait=4)
        check(got > .02, "blank: the stroke painted (%.2f %%)" % got)
        j.tap("Undo", wait=3)
    lobby()
    n = new("a stroke undone", undone)
    check(bool(find("Drawing 1", n)), "blank: a stroke, even undone, keeps the drawing")
    n = new("nothing done again", lambda: None)
    check(bool(find("Drawing 1", n)) and not find("Drawing 2", n), "blank: carry on is still the drawing with something done")
    goal(p, "carry on", "Drawing 1", wait=6)
    check(j.in_jb(), "blank: and it opens (front: %s)" % front())


def walk_count():
    """The number beside the Library's door is what the Library holds: after a drawing, a blank one, and a change made inside it."""
    import re
    p = Person("count")
    fresh()
    to_lobby(p)

    def door():
        for m in ui():
            g = re.match(r"(\d+) items?$", m.text.strip(), re.I)
            if g:
                return int(g.group(1))
        return None

    def held():
        n = library()
        shot("library")
        return next((int(g.group(1)) for m in n for g in [re.match(r"(\d+) items?$", m.text.strip(), re.I)] if g), None)

    def drawing(mark):
        j.tap("Start a new drawing", wait=8)
        if mark:
            j.stroke(.2, .4, .8, .6)
            time.sleep(3)
        back()
        time.sleep(2)
        lobby()
        time.sleep(10)

    def same(name):
        lobby()
        time.sleep(4)
        a = door()
        shot("lobby " + name)
        b = held()
        check(a is not None and a == b, "count: %s: the lobby says %s, the Library holds %s" % (name, a, b))

    # from another room the row counts the Library; in JoyBrush's it counts drawings
    look("lobby at first")
    drawing(False)
    same("after a drawing nobody touched")
    lobby()
    drawing(True)
    same("after a drawing with a mark")
    things()                      # the Library is open: what is in it changes while the lobby waits behind it
    # and a drawing gets another name behind the app's back, as any change the lobby is not told of
    ix = "/sdcard/Android/data/%s/files/joybrush/library.json" % j.PKG
    sh("sed -i 's/Drawing \\([0-9]\\)/Pony \\1/' " + ix)
    named = "\"Pony " in sh("cat " + ix)
    back()
    time.sleep(12)
    check(named and bool(find("Pony ")) and not find("Drawing 1") and not find("Drawing 2"), "count: a drawing renamed while the Library was open has its new name in the lobby's row (renamed: %s)" % named)
    a = door()
    shot("lobby after things came while the Library was open")
    b = held()
    check(a == b and (b or 0) >= 4, "count: things that came while the Library was open: the lobby says %s, the Library holds %s" % (a, b))


def walk_pro():
    """Has things already and wants them in order: found, sorted, renamed, thrown away and brought back."""
    p = Person("pro")
    fresh()
    to_lobby(p)
    goal(p, "the Library, empty", "Open the library")
    look("library empty")
    things()
    restart()
    look("lobby with my things")
    goal(p, "open the Library", "Open the library", wait=6)
    n = look("library with my things")
    check(not find("Neon Bars", n) and not find("My look", n), "pro: All holds my own things, not the app's looks")
    for name, thing in (("film", "Beach day"), ("photo", "Kitten"), ("song", "Lullaby"), ("note", "Song ideas")):
        library()
        goal(p, "look at my " + name, thing, wait=5)
        look("one tap on a " + name)
    library()
    goal(p, "what can I do with it", "hold:Beach day")
    look("a thing held")
    library()
    goal(p, "rename it", "hold:Kitten", "=Rename")
    look("rename")
    sh("input keyevent KEYCODE_MOVE_END; input text 1; input keyevent KEYCODE_ENTER")
    time.sleep(3)
    look("renamed")
    check("Kitten1.png" in sh("ls " + F), "pro: Enter on a real keyboard renames it")
    library()
    goal(p, "throw it away", "hold:Lullaby", "Move to Trash", "Tap again")
    look("trashed")
    check("Lullaby" not in sh("ls " + F), "pro: the song left the folder's top")
    j.tap("Undo", exact=True, wait=6)
    check("Lullaby" in sh("ls " + F), "pro: Undo brings the song back")
    library()
    goal(p, "find it by name", "=Search")
    sh("input text beach")
    time.sleep(3)
    n = look("searching")
    check(bool(find("Beach day", n)) and not find("Lullaby.", n), "pro: a tap on the lens starts a search")
    sh("input keyevent KEYCODE_MOVE_END; input keyevent " + "KEYCODE_DEL " * 5)
    back()
    library()
    goal(p, "sort by name", "Sorted newest first")
    look("sorted by name")
    library()
    goal(p, "choose several", "Choose several", "Beach day", "Song ideas")
    look("two chosen")
    library()
    goal(p, "the other options", "Sort, view and more")
    look("library options")
    back()
    p.goal("the app's looks")
    for _ in range(6):
        if p.tap("Supplies and presets"):
            break
        swipe(900, 1972, 200, 1972, 300)
        p.count("swipe the chips")
        time.sleep(1.5)
    p.done()
    check(bool(find("Neon Bars") or find("SUPPLY") or find("Outrun")), "pro: the app's looks are under Supplies and presets")
    look("supplies")


def walk_toddler():
    """A small child taps everything in the Lobby, then in the Library; nothing the parent made may be gone."""
    p = Person("toddler")
    fresh()
    to_lobby(p)
    things()
    for place in ("the lobby", "the Library"):
        library() if place == "the Library" else lobby()
        before = sh("find " + F + " -type f")
        rnd = random.Random(7)
        for i in range(40):
            x, y = int(W * rnd.uniform(.02, .98)), int(H * rnd.uniform(.04, .97))
            tap_xy(x, y)
            time.sleep(.5)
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
        after = sh("find " + F + " -type f")
        gone = [x for x in before.split("\n") if x.strip() and "/." not in x and x not in after]
        check(not gone, "toddler: nothing in the folder is lost after tapping everything in %s %s" % (place, gone or ""))


def walk_looks():
    """The app's looks in the Library: each card draws its look, and a second visit has them at once."""
    p = Person("looks")
    fresh()
    to_lobby(p)
    goal(p, "a music visual, so the app's looks are there", "Make a new music visual", wait=20)

    lobby()
    t = time.time()
    n = 0
    while time.time() - t < 240 and n < 46:      # MusicScape copies its looks into the folder as it is left
        time.sleep(5)
        n = int(sh("find " + F + " -name '*.vis.json' | wc -l").strip() or 0)
    say("INFO", "looks: %d of the app's looks in the folder %d s after leaving MusicScape" % (n, time.time() - t))

    def supplies(name, waits):
        library()
        for _ in range(6):
            chip = find("Supplies and presets")
            if chip and p.tap("Supplies and presets"):
                time.sleep(3)
                if find("SUPPLY") or find("Neon Bars"):
                    break
                say("INFO", "%s: a tap on the chip at %d,%d opened nothing" % (name, chip.cx, chip.cy))
                shot(name + " chip tapped at %d" % chip.cx)
            swipe(900, 1972, 200, 1972, 300)
            time.sleep(1.5)
        for w in waits:
            time.sleep(w)
            shot("%s after %d s more" % (name, w))

    def log(word):
        return [l for l in sh("logcat -d | grep LookStripPictures").splitlines() if word in l]

    def cards():
        """Every 7th pixel's three colours over the first three rows, all drawn by the time it is asked."""
        w, h, d = j.pixels()
        return [d[4 * (y * w + x) + k] for y in range(220, 1560, 7) for x in range(20, w - 20, 7) for k in range(3)]

    p.goal("the pictures")
    sh("logcat -c")
    supplies("first visit", (1, 6, 12))
    fresh_px = cards()
    for i in range(5):
        swipe(540, 1500, 540, 600, 500)
        time.sleep(12)
        shot("further down %d" % (i + 1))
    p.done()
    drawn, bad = [l for l in log(": drawn") if " 320x240" in l], [l for l in log("still 320x240") if ": drawn" not in l]
    say("INFO", "looks: drawn %d, not drawn %d %s" % (len(drawn), len(bad), bad[:3]))
    check(len(drawn) >= 20 and not bad, "looks: each look draws itself")
    sh("am force-stop " + j.PKG + "; logcat -c")
    restart()
    supplies("second visit", (1, 3))
    again = [l for l in log("still 320x240") if ": drawn" in l]
    check(not again and bool(find("SUPPLY") or find("Neon Bars")), "looks: a second visit has them at once (%d drawn again)" % len(again))
    kept_px = cards()
    off = sum(abs(a - b) for a, b in zip(fresh_px, kept_px)) / len(kept_px)
    check(off < 2, "looks: kept pictures look as they did when drawn (%.2f of 255 apart; 7.8 when the glow was lost)" % off)


def walk_folderdone():
    """DR3-n: a folder that already holds a project this app can't open. The page says how many are there once, not two numbers."""
    p = Person("folder")
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    sh("echo '{\"schemaVersion\": 7, \"name\": \"Holiday\", \"timel' > '%s/Holiday.joyproject'" % F)
    fresh()
    for i in range(20):
        nodes = ui()
        if find("kept here", nodes) or "MainActivity" in front():
            break
        inside = ("USE THIS FOLDER",) if find("Files in JoyCreatorTest", nodes) else ()
        for w in inside + ("=ALLOW", "Let me in", 'ALLOW ACCESS TO "JOYCREATORTEST"', "JoyCreatorTest", "=Documents", "Make my Joy Creator folder",
                           "Continue", "Not now", "Skip", "Got it"):
            n = find(w.strip("="), nodes, w[0] == "=")
            if n:
                tap_xy(n.cx, n.cy)
                break
        else:
            swipe(900, 1200, 150, 1200, 300)
        time.sleep(4)
    time.sleep(3)
    n = look("folder chosen")
    check(bool(find("1 project is kept here", n)), "folder: it says one project is there")
    check(not find("0 projects", n), "folder: and nothing beside it says none")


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
