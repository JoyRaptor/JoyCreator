"""DAY-8: two photos, each on a layer of its own, moved together: a loop round both, the every-layer button, one drag.

  Both move by the same amount, the page shows both while they are in the hand, one Undo takes both back, and Delete empties
  both layers in one step. On the app before, the button answered "Paint can be moved on one layer at a time."
"""
import sys
import time

import jbout as j
from jbday1 import BLUE, ORANGE, TICK, where
from jbday3 import chip, ring
from jbout import check, find, pixels, say, sh, step, swipe, tap, ui


def both():
    return where(ORANGE), where(BLUE)


def near(p, x, y, colour):
    w, h, d = p
    o = (y * w + x) * 4
    return sum(abs(d[o + k] - colour[k]) for k in range(3)) < 90


def corner(colour):
    """The right and top edge of a photo: the middle of what shows hides how far a wide one went."""
    p = pixels()
    w, h, _ = p
    y0 = next((y for y in range(0, h, 2) if near(p, w // 2, y, colour)), 0)
    x0 = next((x for x in range(w - 1, 0, -2) if near(p, x, y0 + 40, colour)), 0)
    return x0, y0


def loop(x0, y0, x1, y1):
    """A loop that took something: on a phone still starting up, the first one can go to shutting Select's settings."""
    for i in range(3):
        ring(x0, y0, x1, y1)
        if find("More actions for the selected paint"):
            return
        say("INFO", "loop %d took nothing" % (i + 1))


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
    loop(.05, .07, .95, .93)
    n = step("a loop round both", look=True)
    check(bool(find("Every layer", n)), "the every-layer button is there for paint")
    chip("every layer")
    time.sleep(2)
    n = step("both in the hand", look=True)
    check(bool(find("Paint on one layer", n)), "every layer's paint is selected")
    o0, b0 = corner(ORANGE), corner(BLUE)
    swipe(a[0], a[1], a[0] + 70, a[1] + 60, 900)
    time.sleep(4)
    step("moved", look=True)
    c, d = both()
    o1, b1 = corner(ORANGE), corner(BLUE)
    go = [o1[0] - o0[0], o1[1] - o0[1], b1[0] - b0[0], b1[1] - b0[1]]
    say("INFO", "right and top edges went: orange %d, %d; blue %d, %d" % tuple(go))
    check(40 < go[0] < 90 and 35 < go[1] < 85, "the orange photo moved")
    check(abs(go[0] - go[2]) < 5 and abs(go[1] - go[3]) < 5, "and the blue one exactly with it")
    check(c[2] > a[2] * .85 and d[2] > b[2] * .85, "both whole")
    tap("Undo (or tap")
    time.sleep(3)
    e, f = both()
    check(abs(e[1] - a[1]) < 12 and abs(f[1] - b[1]) < 12, "one Undo takes both back")
    if find(TICK):
        tap(TICK)
        time.sleep(2)
    loop(.05, .07, .95, .93)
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
    # a loop round a part: after the move everything outside it is faded, right up to the moved paint
    if find(TICK):
        tap(TICK)
        time.sleep(2)
    loop(.25, .15, .75, .85)
    chip("every layer")
    time.sleep(2)
    swipe(540, 1600, 610, 1660, 900)
    time.sleep(4)
    step("a part moved", look=True)
    p = pixels()
    check(near(p, 600, 1800, BLUE), "the moved part is in full colour")
    check(not near(p, 600, 1985, BLUE) and not near(p, 895, 1700, BLUE), "what is right beside it is faded")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
