"""DAY-8: two photos, each on a layer of its own, moved together: a loop round both, the every-layer button, one drag.

  Both move by the same amount, the page shows both while they are in the hand, one Undo takes both back, and Delete empties
  both layers in one step. On the app before, the button answered "Paint can be moved on one layer at a time."
"""
import sys
import time

import jbout as j
from jbday1 import BLUE, ORANGE, TICK, where
from jbday3 import chip, ring
from jbout import check, find, say, sh, step, swipe, tap, ui


def both():
    return where(ORANGE), where(BLUE)


def main():
    j.png("/tmp/a.png", 900, 700, ORANGE)
    j.png("/tmp/b.png", 900, 700, BLUE)
    j.new_drawing()
    j.push("/tmp/a.png", "a.png")
    j.push("/tmp/b.png", "b.png")
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    sh("logcat -c")
    sh("am start -n %s --es jb_test_import a.png,b.png" % j.JB)
    for _ in range(40):
        time.sleep(1)
        if "placed 2 of 2" in sh("logcat -d -s JoyBrushImport"):
            break
    time.sleep(4)
    tap(TICK)
    time.sleep(2)
    a, b = both()
    say("INFO", "orange %s blue %s" % (a, b))
    check(a[2] > 50 and b[2] > 50, "both photos are on the page")
    tap("tap a line to pick it")
    if find("Select all lines", ui()):
        j.back()
    ring(.13, .17, .86, .87)
    n = step("a loop round both", look=True)
    check(bool(find("Every layer", n)), "the every-layer button is there for paint")
    chip("every layer")
    time.sleep(2)
    n = step("both in the hand", look=True)
    check(bool(find("Paint on one layer", n)), "every layer's paint is selected")
    swipe(a[0], a[1], a[0] + 70, a[1] + 60, 900)
    time.sleep(4)
    step("moved", look=True)
    c, d = both()
    say("INFO", "orange %s blue %s" % (c, d))
    check(abs(c[0] - a[0] - 70) < 25 and abs(c[1] - a[1] - 60) < 25, "the orange photo moved")
    check(abs(d[0] - b[0] - 70) < 25 and abs(d[1] - b[1] - 60) < 25, "and the blue one with it")
    check(c[2] > a[2] * .85 and d[2] > b[2] * .85, "both whole")
    tap("Undo (or tap")
    time.sleep(3)
    e, f = both()
    check(abs(e[1] - a[1]) < 12 and abs(f[1] - b[1]) < 12, "one Undo takes both back")
    if find(TICK):
        tap(TICK)
        time.sleep(2)
    ring(.13, .17, .86, .87)
    chip("every layer")
    time.sleep(2)
    tap("Delete", exact=True)
    time.sleep(3)
    step("both deleted", look=True)
    e, f = both()
    check(e[2] < a[2] // 20 and f[2] < b[2] // 20, "Delete takes both")
    tap("Undo (or tap")
    time.sleep(3)
    e, f = both()
    check(e[2] > a[2] * .85 and f[2] > b[2] * .85, "and one Undo brings both back")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
