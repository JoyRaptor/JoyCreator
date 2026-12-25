"""DAY-1: a collage as someone does it who comes from Infinite Painter or Concepts.

  Two photos in; the row over a photo leads with colour, distort and bend; Duplicate puts the copy on its own layer, one Undo
  takes it away; with Select in the hand a tap picks up the photo under it, and the next one; Delete takes that one and no
  other; a quick pinch shows the whole page and the zoom label goes to 100% and back.
"""
import sys
import time

import jbfinger as g
import jbfirst as f
import jbout as j
from jbout import changed, check, find, pixels, say, sh, step, tap, tap_xy, ui

ORANGE, BLUE = (255, 140, 0), (20, 90, 220)
TICK = "Done: let go of the selection"


def where(colour, p=None, near=90):
    """The middle of what is [colour] on the page, and its share of the page. Half of it may be faded."""
    w, h, d = p or pixels()
    x0, y0, x1, y1 = j.page_box(w, h)
    xs, ys, n = 0, 0, 0
    for y in range(y0, y1, 6):
        for x in range(x0, x1, 6):
            o = (y * w + x) * 4
            if abs(d[o] - colour[0]) + abs(d[o + 1] - colour[1]) + abs(d[o + 2] - colour[2]) < near:
                xs += x; ys += y; n += 1
    return (xs // n, ys // n, n) if n else (0, 0, 0)


def pick(at):
    tap_xy(at[0], at[1])
    time.sleep(3)
    return ui()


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
    n = step("two photos in", look=True)
    check(all(find(k, n) for k in ("Adjust colour", "Distort", "Bend this")), "a photo's row has colour, distort and bend")
    tap("Distort: move each corner", n)
    n = step("distort on", look=True)
    check(bool(find("Distort is on", n)), "Distort is one tap and shows that it is on")
    tap("Distort is on", n)
    n = ui()
    before = pixels()
    check(tap("Duplicate", n, exact=True), "Duplicate is tapped")
    time.sleep(3)
    n = step("a copy", look=True)
    check(changed(before, pixels()) > .003, "a copy stands beside it")
    check(bool(find("Distort: move each corner", n)), "the copy is a picture too, and selected")
    tap("Undo (or tap", n)
    time.sleep(3)
    n = ui()
    if find(TICK, n):
        tap(TICK, n)
    time.sleep(2)
    a = where(ORANGE); b = where(BLUE)
    say("INFO", "orange %s blue %s" % (a, b))
    clean = pixels()

    check(tap("tap a line to pick it"), "Select into the hand")
    n = ui()
    if find("Select all lines", n):
        j.back()
    check(a[2] > 50 and b[2] > 50, "both photos are on the page")
    n = pick(a)
    step("tapped the orange photo", look=True)
    check(bool(find("Distort: move each corner", n)), "a tap picks up the photo under it")
    n = pick(b)
    step("tapped the blue photo", look=True)
    check(bool(find("Distort: move each corner", n)), "a tap on the next photo picks that one")
    tap("Delete", n, exact=True)
    time.sleep(3)
    check(where(BLUE)[2] < b[2] // 20 and where(ORANGE)[2] > a[2] * .9, "Delete takes the blue one only")
    tap("Undo (or tap")
    time.sleep(3)
    check(where(BLUE)[2] > b[2] * .8, "one Undo brings it back")
    if find(TICK):
        tap(TICK)
        time.sleep(2)

    w, h = j.size_now
    whole = where(ORANGE)
    if not check(f.fingers_ready(), "the touch screen can be driven with two fingers"):
        return
    # apart slowly, then together quickly
    def spread(d0, d1, steps):
        f.fingers([{0: (w * .5 - (d0 + (d1 - d0) * i / steps) / 2, h * .5, .5), 1: (w * .5 + (d0 + (d1 - d0) * i / steps) / 2, h * .5, .5)}
                   for i in range(steps + 1)])
        time.sleep(1.5)
    spread(200, 700, 40)
    n = step("zoomed in", look=True)
    zoomed = pixels()
    check(changed(clean, zoomed) > .02, "two fingers apart zoom in")
    spread(700, 200, 3)
    n = step("after a quick pinch", look=True)
    back = where(ORANGE)
    say("INFO", "orange was %s, now %s" % (whole, back))
    check(whole[2] > 50 and abs(back[0] - whole[0]) < 30 and abs(back[1] - whole[1]) < 30, "a quick pinch shows the whole page again")
    spread(700, 200, 3)
    check(changed(zoomed, pixels()) < .02, "the same again goes back to where it was")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
