"""JB-g1 and JB-g2, two reports from the owner's Note 20 (12-27), on a screen of that phone's shape (1080 x 2400, 412 dp wide,
a cut-out at the top, gesture bar).

  The tool strip dragged by its grip to the right ends at the screen's edge, with the layers shut and with them open (it was a
  layer column's width off it). The tilt pad shows with watercolour, with its water drop, and is away with ink and pencil.
"""
import sys
import time

import jbout as j
from jbout import check, find, open_layers, say, sh, step, swipe, tap, ui

GRIP = "Move the tool strip"
SIZE = "drag up or down, or tap for a slider"


def to_the_right(top):
    """Drags the grip to the right edge, [top] px down."""
    g = find(GRIP)
    if not check(bool(g), "the strip has its grip"):
        return None
    swipe(g.cx, g.cy, W - 12, top, 900)
    time.sleep(2)
    return ui()


def hugs(n, words):
    s = find(SIZE, n)
    gap = (W - s.b[2]) if s else None
    say("INFO", "%s: %s px from the edge (%s)" % (words, gap, s.b if s else "no strip"))
    check(gap is not None and gap <= 3 * DENS, words)


def main():
    global W, H, DENS
    sh("wm size 1080x2400; wm density 420")
    sh("cmd overlay enable com.android.internal.display.cutout.emulation.tall")
    sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
    time.sleep(12)
    W, H, DENS = 1080, 2400, 420 / 160
    j.size_now = (W, H)
    j.new_drawing()
    n = to_the_right(H // 2)
    step("layers shut, strip on the right", look=True)
    hugs(n, "with the layers shut the strip ends at the right edge")
    open_layers(n)
    time.sleep(1.5)
    n = ui()
    step("layers opened over the strip", look=True)
    hugs(n, "layers opened: it stays at the edge, under them")
    n = to_the_right(H // 3)
    step("let go beside the layers", look=True)
    hugs(n, "let go beside the layers: at the edge")
    size, plus = find(GRIP, n), find("Paper", n)
    check(bool(size and plus) and size.b[1] >= plus.b[3], "and below them, not over them")
    tap("Layers", n, exact=True)
    time.sleep(1.5)

    check(j.menu_tap("Joybot") or j.menu_tap("menu"), "the menu opens")
    tap("Tilt:")
    if not tap("Tilt pad", exact=True):
        check(False, "the Tilt pad row is there")
    time.sleep(1)
    step("the tilt pad switched on", look=True)
    time.sleep(8)                       # the hint that says when the pad shows can be all the screen reader sees
    for _ in range(3):                  # the menu may stay open: shut it, never one Back more
        n = ui()
        if find("tap again for the brushes", n) and not (find("Tilt with phone", n) or find("Tilt:", n)):
            break
        j.back()
    for name, shelf, pad in (("Wash", "Watercolour", True), ("Pencil", "All", False), ("Round", "Watercolour", True)):
        if not check(j.pick_brush(name, shelf), "%s from the drawer" % name):
            continue
        time.sleep(3)
        n = ui()
        step("%s in the hand" % name, look=True)
        p, w = find("Tilt pad", n), find("Water: ", n)
        say("INFO", "%s: pad %s, drop %s" % (name, p.b if p else None, w.b if w else None))
        check(bool(p) == pad, "%s: the tilt pad is %s" % (name, "there" if pad else "away"))
        check(bool(w) == pad, "%s: the water drop is %s" % (name, "there" if pad else "away"))
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        main()
    finally:
        sh("cmd overlay disable com.android.internal.display.cutout.emulation.tall")
        sh("wm size 1080x2220; wm density 315")
    j.finish()
