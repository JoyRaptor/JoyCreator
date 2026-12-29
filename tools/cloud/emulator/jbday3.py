"""DAY-5: a paint selection put together from loops: one, another added, a piece cut out, then the rest of the page.

  A photo fills the middle of the page. A loop takes a piece of it as paint; + and a second loop take another; the - and a
  loop inside the first take a hole out of it; Delete then empties exactly those pieces. "Select the rest" does the opposite.
"""
import sys
import time

import jbmess as m
import jbout as j
from jbday1 import ORANGE, where
from jbout import check, find, pixels, say, sh, step, tap, ui

TICK = "Done: let go of the selection"


def spots(names):
    """Whether the photo's colour is at each named place (shares of the screen)."""
    w, h, d = pixels()
    out = {}
    for k, (x, y) in names.items():
        o = (int(h * y) * w + int(w * x)) * 4
        out[k] = abs(d[o] - ORANGE[0]) + abs(d[o + 1] - ORANGE[1]) + abs(d[o + 2] - ORANGE[2]) < 90
    return out


BAR = {"+": 190 / 290, "-": 210 / 290, "every layer": 169 / 290, "done": 231 / 290}


def chip(name):
    """A button of the bar at the foot of the screen, for a paint loop: Android's screen reader gives it no place there."""
    w, h = j.size_now
    j.tap_xy(int(w * BAR[name]), int(h * 579 / 596))
    time.sleep(1.5)


def ring(x0, y0, x1, y1):
    """A loop round a box given in shares of the screen."""
    w, h = j.size_now
    pts = [(x0, y0), (x1, y0), (x1, y1), (x0, y1), (x0, y0 + .005)]
    drag(pts)
    time.sleep(2)


def drag(pts):
    w, h = j.size_now
    path = []
    for (a, b), (c, d) in zip(pts, pts[1:]):
        path += [(a + (c - a) * i / 8, b + (d - b) * i / 8) for i in range(8)]
    path.append(pts[-1])
    cmd = ["input motionevent DOWN %d %d" % (w * path[0][0], h * path[0][1])]
    cmd += ["input motionevent MOVE %d %d" % (w * x, h * y) for x, y in path[1:]]
    cmd.append("input motionevent UP %d %d" % (w * path[-1][0], h * path[-1][1]))
    sh("; ".join(cmd), 120)


def main():
    j.png("/tmp/a.png", 900, 1200, ORANGE)
    j.new_drawing()
    j.push("/tmp/a.png", "a.png")
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    sh("logcat -c")
    sh("am start -n %s --es jb_test_import a.png" % j.JB)
    for _ in range(40):
        time.sleep(1)
        if "placed 1 of 1" in sh("logcat -d -s JoyBrushImport"):
            break
    time.sleep(4)
    tap(TICK)
    time.sleep(2)
    say("INFO", "photo %s" % (where(ORANGE),))
    at = {"first": (.25, .40), "hole": (.40, .40), "second": (.75, .55), "between": (.58, .47)}
    check(all(spots(at).values()), "the photo is under every place used here")
    tap("tap a line to pick it")
    if find("Select all lines", ui()):
        j.back()
    ring(.18, .33, .50, .47)
    n = step("one loop", look=True)
    check(bool(find("Add: another loop", n)) and bool(find("Cut: a loop", n)), "paint selected offers + and -")
    chip("+")
    ring(.65, .50, .85, .60)
    step("a second loop added", look=True)
    chip("-")
    ring(.35, .37, .45, .43)
    n = step("a hole cut out of the first", look=True)
    tap("Delete", n, exact=True)
    time.sleep(3)
    step("deleted", look=True)
    got = spots(at)
    say("INFO", "photo left at %s" % got)
    check(got == {"first": False, "hole": True, "second": False, "between": True}, "exactly the pieces go; the hole and the rest stay")
    tap("Undo (or tap")
    time.sleep(3)
    if find(TICK):
        tap(TICK)
        time.sleep(2)
    check(all(spots(at).values()), "one Undo brings them back")
    ring(.18, .33, .50, .47)
    tap("More actions for the selected paint")
    check(tap("Select the rest"), "More has Select the rest")
    time.sleep(3)
    n = step("the rest", look=True)
    tap("Delete", n, exact=True)
    time.sleep(3)
    got = spots(at)
    check(got["first"] and got["hole"] and not got["second"] and not got["between"], "only the loop's piece is left (%s)" % got)
    # DAY-9: a tap takes the paint of one colour
    if find(TICK):
        tap(TICK)
        time.sleep(1)
    if not find("A tap selects by colour: on", ui()):
        tap("tap a line to pick it")
    check(tap("A tap selects by colour: on"), "Select's settings have the colour tap")
    j.back()
    time.sleep(1)
    w, h = j.size_now
    j.tap_xy(int(w * .25), int(h * .40))
    time.sleep(3)
    n = step("a colour tapped", look=True)
    check(bool(find("How close a colour counts", n)), "the bar has how close a colour counts")
    tap("Delete", n, exact=True)
    time.sleep(3)
    step("the colour deleted", look=True)
    check(not spots(at)["first"], "the piece of that colour is gone")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
