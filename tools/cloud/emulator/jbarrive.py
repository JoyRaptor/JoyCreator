"""BRA-1: someone arrives in JoyBrush with their brushes from Photoshop, Procreate and Krita.

  python3 jbarrive.py <walk> [<walk> ...]    walks: sets, twice, broken, find, big, second,
                                             wrong, remove, kill, fullphone, many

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


def raw_said():
    return [x for x in sh("logcat -d -s JoyBrushImport", 60).split("\n") if "import said:" in x]


def bring(name, local=None, limit=240):
    """One file brought in on a fresh start; the sentence the person reads, or ''."""
    j.push(local or FILES + "/" + name, name)
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    old = set(raw_said())           # clearing the log does not always take: an old answer is not this file's
    sh("am start -n %s --es jb_test_brush_import '%s'" % (j.JB, name))
    end = time.time() + limit
    while time.time() < end:
        s = [x for x in raw_said() if x not in old]
        if s:
            time.sleep(1)
            s = s[-1].split("import said:", 1)[1].strip()
            say("INFO", "%s: %s" % (name, s))
            return s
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
    n = ui()
    for w in ("Tip", "Second tip"):
        check(find(w, n, exact=True), "the brush's settings show its " + w.lower())
    check(j.in_jb(), "JoyBrush is still in front")


# ---- BIM-h: the brush import hunt ------------------------------------------------------------------------------------

SHELF = "/sdcard/Documents/JoyCreatorTest/Supplies/Brushes"


def on_disk():
    return [x for x in sh("ls -1 '%s' 2>/dev/null" % SHELF).split("\n") if x.strip()]


def big(name, n, tip=64):
    out = "/tmp/" + name
    subprocess.run([sys.executable, HERE + "/../../make_test_abr.py", out, str(n), str(tip)], check=True)
    return out


def flow(words, limit=180):
    """Waits for a line of the brush log that holds `words`, and gives it."""
    end = time.time() + limit
    while time.time() < end:
        for x in reversed(sh("logcat -d -s JoyBrushImport", 60).split("\n")):
            if words in x:
                return x.split("):", 1)[-1].strip()
        time.sleep(1)
    return ""


def walk_wrong():
    """Files with the wrong ending, nothing in them, or packed another way."""
    sh("rm -f '%s'/*.brush.json" % SHELF)      # on a shelf of its own, whatever walks ran before
    j.new_drawing()
    for real, name in (("Photoshop old.abr", "Old inks.brushset"), ("Procreate set.brushset", "Pencils.zip"), ("Krita set.bundle", "Leaves.abr")):
        s = bring(name, FILES + "/" + real)
        check(s.startswith("Added"), "%s, named %s, comes in: %s" % (real, name, s))
    n0 = len(on_disk())
    for name, data in (("Nothing.abr", b""), ("Page.abr", b"<!DOCTYPE html><html>sign in</html>"), ("Packed.rar", b"Rar!\x1a\x07\x00" + bytes(64))):
        with open("/tmp/" + name, "wb") as f:
            f.write(data)
        s = bring(name, "/tmp/" + name)
        check(bool(s) and not s.startswith("Added") and "xception" not in s, "%s: %s" % (name, s))
        shot("refused " + name)
    check(len(on_disk()) == n0, "none of them left a file behind")


def walk_remove():
    """A set taken out from the shelf, and back with Undo; the drawer follows."""
    j.new_drawing()
    if not on_disk():
        bring("Photoshop old.abr")
    s = bring("Photoshop set.abr")
    check(s.startswith("Added 10"), "a set of ten: " + s)
    all_before = on_disk()
    if not find("Find a brush", ui()):
        shelf()
    n = step("set with its button", look=True)
    if not check(bool(find("Remove Photoshop set", n)), "the open set has a Remove button"):
        return
    sh("logcat -c")
    tap("Remove Photoshop set", n, wait=0)
    said_it = flow("set removed:", 60)
    n = ui()                             # the banner stays some seconds, and reading the screen takes most of them here
    check(tap("Undo", n, True, wait=0), "Undo is offered")
    check("10 brushes are in Trash" in said_it, said_it)
    check(bool(find("Find a brush", n)) and not find("Photoshop set  (", n), "the drawer shows the shelf without it")
    said_it = flow("set put back:", 60)
    shot("put back")
    check("is back" in said_it, said_it)
    check(on_disk() == all_before, "the same files are back")
    check(bool(find("Photoshop set  (10)", ui())), "and the set is on the shelf again")
    step("after undo", look=True)


def walk_kill():
    """The app is killed while a set of 200 comes in; it is brought in again."""
    j.new_drawing()
    out = big("Kill set.abr", 200)
    n0 = len(on_disk())
    j.push(out, "Kill set.abr")
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    sh("logcat -c")
    sh("am start -n %s --es jb_test_brush_import '%s'" % (j.JB, "Kill set.abr"))
    end = time.time() + 240
    while time.time() < end and len(on_disk()) - n0 < 60:
        time.sleep(.3)
    sh("am force-stop " + j.PKG)
    some = len([x for x in on_disk() if "joytmp" not in x]) - n0
    check(0 < some < 200, "killed with %d of 200 in the folder" % some)
    s = bring("Kill set.abr", out, limit=600)
    files = [x for x in on_disk() if "bench brush" in x]
    check(len(files) == 200, "after bringing it in again there are %d of 200" % len(files))
    check(not [x for x in files if "joytmp" in x], "no unfinished file is left")
    check("were already in your brushes" in s and s.startswith("Added %d " % (200 - some)), "the sentence counts right: " + s)
    n = ui()
    if not find("Find a brush", n):
        shelf()
    check(bool(find("Kill set  (200)", ui())), "the shelf shows one set of 200")
    step("whole after the kill", look=True)


def walk_fullphone():
    """The phone fills up while a set comes in."""
    j.new_drawing()
    out = big("Full set.abr", 200, 200)
    j.push(out, "Full set.abr")
    n0 = len(on_disk())
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    sh("logcat -c")
    sh("am start -n %s --es jb_test_brush_import '%s'" % (j.JB, "Full set.abr"))
    end = time.time() + 240
    while time.time() < end and len(on_disk()) - n0 < 10:
        time.sleep(.3)
    left = int(sh("df -k /data | tail -1").split()[3])
    sh("fallocate -l %d /data/local/tmp/jbfull.bin; dd if=/dev/zero of=/data/local/tmp/jbfull2.bin bs=4096 count=100000 2>/dev/null" % ((left - 200) * 1024), 600)
    say("INFO", "free now: %s" % sh("df -k /data | tail -1").strip())
    s = flow("import said:", 300)
    time.sleep(1)
    step("full phone", look=True)
    came = len([x for x in on_disk() if "joytmp" not in x]) - n0
    check(0 < came < 200, "%d of 200 came in before it was full" % came)
    check("phone is full" in s and "Added %d " % came in s, "it says so, and how many came: " + s)
    sh("rm -f /data/local/tmp/jbfull.bin /data/local/tmp/jbfull2.bin")
    time.sleep(2)
    s = bring("Full set.abr", out, limit=600)
    n = len(on_disk()) - n0
    check(n == 200 and s.startswith("Added %d " % (200 - came)), "with room again the rest comes: %d of 200, %s" % (n, s))


def walk_many():
    """Finding and starring among hundreds."""
    j.new_drawing()
    s = bring("Many.abr", big("Many.abr", 500, 48), limit=1200)
    check(s.startswith("Added 500"), s)
    if not find("Find a brush", ui()):
        shelf()
    n = ui()
    f = find("Find a brush", n)
    time.sleep(8)
    sh("logcat -c")
    sh("dumpsys gfxinfo %s reset" % j.PKG)
    tap_xy(f.cx, f.cy)
    time.sleep(2)
    sh("input text bench")
    time.sleep(2)
    sh("input text %s4")
    sh("input text 87")
    time.sleep(5)
    n = step("found one of 500", look=True)
    rows = [x for x in n if "Hold for its settings" in x.desc]
    slow = [int(x.split("duration=")[1].split("ms")[0]) for x in sh("logcat -d -s OpenGLRenderer").split("\n") if "Davey" in x and "duration=" in x]
    say("INFO", "the screen stood still longest, while typing: %s ms" % sorted(slow)[-3:])
    for x in sh("logcat -d -s JoyBrushDrawer").split("\n")[-12:]:
        say("INFO", "drawer: " + x[-90:])
    check(len(rows) == 1 and "487" in rows[0].desc, "typing its number finds the one: %s" % [x.desc[:30] for x in rows][:5])
    say("INFO", " / ".join(x.strip() for x in sh("dumpsys gfxinfo " + j.PKG).split("\n") if "percentile" in x or "Janky" in x)[:300])
    check(tap("Star TEST bench brush 487", n), "it can be starred there")
    tap("Clear: back to the shelf")
    time.sleep(2)
    tap("Your starred brushes")
    time.sleep(3)
    n = step("mine", look=True)
    check(bool(find("TEST bench brush 487. Hold", n)), "and stands in Mine")
    shelf()
    n = ui()
    sh("logcat -c")
    t = time.time()
    if check(tap("Remove Many", n, wait=0), "the set of 500 can be removed"):
        s = flow("set removed:", 600)
        say("INFO", "removed in %.0f s" % (time.time() - t))
        check("500 brushes are in Trash" in s, s)
        t = time.time()
        if check(tap("Undo", exact=True, wait=0), "Undo is offered"):
            check("is back" in flow("set put back:", 600), "back in %.0f s" % (time.time() - t))
            shelf_star = tap("Your starred brushes")
            time.sleep(3)
            check(shelf_star and bool(find("TEST bench brush 487. Hold", ui())), "the star is still on it")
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
