"""BRA-1: someone arrives in JoyBrush with their brushes from Photoshop, Procreate and Krita.

  python3 jbarrive.py <walk> [<walk> ...]    walks: sets, twice, broken, find, big, second

The files are ours (tools/make_arrival_brushes.py), read from the checkout's test resources. They go in through the debug
door the picker's answer takes, so no system picker is touched. Pictures of the Imported shelf are the evidence: each row is
the painting engine's own stroke with that brush.
"""
import os
import subprocess
import sys
import time

import jbout as j
from jbout import adb, back, check, find, hold, say, sh, shot, step, stroke, tap, tap_xy, ui

HERE = os.path.dirname(os.path.abspath(__file__))
FILES = os.path.abspath(HERE + "/../../../joybrush/core/src/jvmTest/resources/arrivals")
BRUSH = "tap again for the brushes"


def said():
    return [x.split("import said:", 1)[1].strip() for x in sh("logcat -d -s JoyBrushImport", 60).split("\n") if "import said:" in x]


def bring(name, local=None, limit=240):
    """One file brought in on a fresh start; the sentence the person reads, or ''."""
    j.push(local or FILES + "/" + name, name)
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    sh("logcat -c")
    sh("am start -n %s --es jb_test_brush_import '%s'" % (j.JB, name))
    end = time.time() + limit
    while time.time() < end:
        s = said()
        if s:
            time.sleep(1)
            say("INFO", "%s: %s" % (name, s[-1]))
            return s[-1]
        time.sleep(1)
    check(False, "%s: the import said nothing in %d s" % (name, limit))
    return ""


def drawer():
    """The brush drawer open, whatever was in hand."""
    for _ in range(3):
        n = ui()
        if find("Import…", n) or find("Hold for its settings.", n):
            return n
        tap(BRUSH, n)
        time.sleep(1.5)
    return ui()


def shelf():
    """On Imported, however far down the shelf names it stands."""
    n = drawer()
    for _ in range(4):
        if find("Imported brushes", n):
            tap("Imported brushes", n)
            time.sleep(2)
            return True
        rows = [x for x in n if "Scroll" in x.cls and x.b[3] - x.b[1] > 200]
        if not rows:
            return False
        b = min(rows, key=lambda x: x.b[2] - x.b[0]).b
        j.swipe((b[0] + b[2]) // 2, b[3] - 60, (b[0] + b[2]) // 2, b[1] + 60)
        time.sleep(1)
        n = ui()
    return False


def down(name, most=4):
    """Pictures of the list from its top to its end."""
    last = None
    for k in range(most):
        time.sleep(4)                      # the emulator paints each row's stroke in software
        shot("%s_%d" % (name, k))
        n = ui()
        rows = [x for x in n if "Scroll" in x.cls and x.b[3] - x.b[1] > 200]
        if not rows:
            return
        b = max(rows, key=lambda x: x.b[2] - x.b[0]).b
        names = [x.desc for x in n if "Hold for its settings" in x.desc]
        if names == last:
            return
        last = names
        j.swipe((b[0] + b[2]) // 2, b[3] - 40, (b[0] + b[2]) // 2, b[1] + 60, 900)


def walk_sets():
    """One file of each kind, and what its brushes look like on the shelf."""
    j.new_drawing()
    for name in ("Photoshop set.abr", "Procreate set.brushset", "Krita set.bundle", "Photoshop old.abr"):
        s = bring(name)
        check(s.startswith("Added"), "%s comes in: %s" % (name, s))
        shot("said " + name)
        n = ui()
        if find("Find a brush", n):
            say("INFO", "%s: the drawer opened by itself on what came in" % name)
        else:
            say("INFO", "%s: nothing shows where they are" % name)
            shelf()
        step("arrived " + name, look=True)
        down("rows " + name)


def walk_twice():
    j.new_drawing()
    bring("Photoshop set.abr")
    s = bring("Photoshop set (1).abr")
    check("already" in s or "Nothing was added" in s, "the same set again adds nothing: " + s)
    step("the same set again", look=True)


def walk_broken():
    j.new_drawing()
    s = bring("Broken set.abr")
    check(bool(s) and "Exception" not in s, "a file cut off half way: " + s)
    step("broken file", look=True)
    s = bring("All sets.zip")
    check(s.startswith("Added 28") or "already" in s, "a zip of three sets (all there already when `sets` ran before): " + s)
    step("zip of sets", look=True)
    down("zip")


def walk_find():
    """Finding a brush, holding it for its settings, and getting back to the one before."""
    j.new_drawing()
    bring("Krita set.bundle")
    step("arrived", look=True)
    n = drawer()
    field = find("Find a brush", n)
    if not check(bool(field), "the drawer has a Find field"):
        return
    tap_xy(field.cx, field.cy)
    time.sleep(3)
    n = step("find open", look=True)
    check(not find("tap again for the smudge", n), "the tool strip does not show through the drawer")
    sh("input text leaf")
    time.sleep(6)
    n = step("find leaf", look=True)
    rows = [x for x in n if "Hold for its settings" in x.desc]
    check(len(rows) == 2 and all("leaf" in x.desc.lower() for x in rows), "typing leaf shows the two leaves: %s" % [x.desc[:24] for x in rows])
    if rows:
        tap_xy(rows[0].cx, rows[0].cy)
        time.sleep(2)
    n = step("picked", look=True)
    check(not find("Find a brush", n), "one tap picks it and the drawer goes")
    w, h, _ = j.pixels()
    before = j.pixels()
    stroke(.2, .4, .8, .4, 900)
    time.sleep(3)
    check(j.changed(before, j.pixels()) > .001, "and it paints")
    step("painted", look=True)
    drawer()
    n = ui()
    f = find("Find a brush", n)
    if f:
        tap_xy(f.cx, f.cy)
        time.sleep(2)
        sh("input text lost")
        time.sleep(4)
        n = ui()
        if check(hold("Hold for its settings.", n), "a row can be held"):
            time.sleep(3)
            n = step("settings of a brought in brush", look=True)
            line = find("Not carried over", n)
            check(bool(line), "its settings say what stayed behind: " + (line.text if line else "nothing"))


def walk_big():
    """A set of 200: how long, the Stop button's line, and the shelf scrolled."""
    j.new_drawing()
    out = "/tmp/Big set.abr"
    subprocess.run([sys.executable, HERE + "/../../make_test_abr.py", out, "200", "96"], check=True)
    t = time.time()
    s = bring("Big set.abr", out, limit=900)
    say("INFO", "200 brushes in %.0f s" % (time.time() - t))
    check(s.startswith("Added 200"), "a big set comes in: " + s)
    step("big set", look=True)
    down("big", 6)
    m = [x.strip() for x in sh("dumpsys meminfo " + j.PKG).split("\n") if "TOTAL" in x or "Java Heap" in x]
    say("INFO", "memory after scrolling: " + " / ".join(m[:3]))
    check(j.in_jb(), "JoyBrush is still in front")


def walk_second():
    """BRA-c, PRV-a: a tip alone and with a second tip, stroke beside stroke; the pictures it is made of, in its settings."""
    j.new_drawing()
    subprocess.run([sys.executable, HERE + "/../../make_arrival_brushes.py", "/tmp/arr"], check=True)
    s = bring("Second tips.abr", "/tmp/arr/Second tips.abr")
    check(s.startswith("Added 6"), "the set with second tips comes in: " + s)
    check("second tip" not in s, "no second tip is said to be left behind")
    if not find("Find a brush", ui()):
        shelf()
    down("second", 5)
    for _ in range(6):
        n = ui()
        if find("B leaf, grit darkens", n):
            break
        rows = [x for x in n if "Scroll" in x.cls and x.b[3] - x.b[1] > 200]
        b = max(rows, key=lambda x: x.b[2] - x.b[0]).b
        j.swipe((b[0] + b[2]) // 2, b[1] + 80, (b[0] + b[2]) // 2, b[3] - 60, 700)
        time.sleep(2)
    hold("B leaf, grit darkens", ui())
    time.sleep(4)
    shot("editor")
    seen = set()
    for k in range(30):
        n = ui()
        for w in ("Tip picture", "Second tip's picture"):
            if w not in seen and find(w, n):
                seen.add(w)
                shot("editor " + w)
        if len(seen) == 2:
            break
        if k % 5 == 0:
            shot("editor at %d" % k)
        w, h = j.size()
        x = (w - 5, int(w * .5), int(w * .3))[k % 3]
        j.swipe(x, int(h * .92), x, int(h * .76), 500)   # from three places: a slider or a graph may hold one
        time.sleep(1.5)
    for w in ("Tip picture", "Second tip's picture"):
        check(w in seen, "the brush's settings show its " + w.lower())
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    for w in sys.argv[1:]:
        try:
            globals()["walk_" + w]()
        except SystemExit:
            break
        except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
            import traceback
            traceback.print_exc()
            say("FAIL", "the walk itself stopped: %r" % e)
            shot("walk_stopped")
    j.finish()
