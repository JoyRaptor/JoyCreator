"""JB-FINGERS: the finger and pen modes on a real touch screen, several fingers at once (jbfirst.fingers), never `input tap`.

  python3 jbfinger.py kids   Kids with a brush of every kind of engine
  python3 jbfinger.py        Draw before and after a pen, the four-finger jobs, Present's locks, Kids and its way out.
"""
import math
import sys
import threading
import time

import jbfirst as f
import jbout as j
from jbout import check, find, pixels, say, shot, tap, ui


def hand(n, x=.2, y=.42):
    w, h = j.size_now
    return {k: (w * (x + .17 * k), h * (y + .03 * (k % 2)), .5) for k in range(n)}


def moved(at, dx, dy): return {k: (x + dx, y + dy, p) for k, (x, y, p) in at.items()}


def finger_tap(n):
    """Down and up in two steps: a slow emulator took longer than a tap may last over four."""
    f.fingers([hand(n)])
    time.sleep(1.5)


def drag(n, dx, dy, steps=20, stay=2, picture=None, at=None):
    """[n] fingers go dx, dy (shares of the screen) and stay; [picture] is taken while they are still down."""
    w, h = j.size_now
    a = at or hand(n)
    frames = [moved(a, w * dx * i / steps, h * dy * i / steps) for i in range(steps + 1)]
    frames += [frames[-1]] * (200 if picture else stay)
    t = threading.Thread(target=f.fingers, args=(frames,))
    t.start()
    if picture:
        time.sleep(2.2)
        shot(picture)
    t.join()
    time.sleep(1.5)


def pen(y0, y1):
    w, h = j.size_now
    f.fingers([{0: (w * (.15 + .6 * i / 30), h * (y0 + (y1 - y0) * i / 30), .6)} for i in range(31)], tool=1)
    time.sleep(2.5)


def same(a, b, than=.0004): return j.changed(a, b) < than


def ink(a, b): return "%.2f %%" % (100 * j.changed(a, b))


def words(part, tries=4):
    for _ in range(tries):
        if find(part, ui()):
            return True
        time.sleep(.4)
    return False


def mode(name, hold=False):
    """Picks a mode in Joybot's panel."""
    tap("ask it to add layers")
    n = ui()
    if not any(m.text == "Kids" or m.text.replace("✓", "").strip() == "Kids" for m in n):
        tap("Fingers and pen: ")
        n = ui()
    row = next((m for m in n if m.text.replace("✓", "").strip() == name), None)
    if not check(bool(row), "%s is in Joybot's panel" % name):
        shot("no_mode_" + name)
        return
    if name == "Present":
        shot("panel")
    if any("Kids is on: hold here" in m.text for m in n):
        shot("kids_panel")
        print("the way out of Kids is in Joybot's panel")
    if hold:
        j.swipe(row.cx, row.cy, row.cx, row.cy, 2600)
    else:
        j.tap_xy(row.cx, row.cy)
    time.sleep(1)


ROWS = [(.3, 0), (.42, 1), (.54, 2), (.66, 3)]


def four_lines(late=0):
    """Four fingers paint a wavy line each, at once; each lands [late] steps after the one before."""
    w, h = j.size_now
    n = 40 + 3 * late
    f.fingers([{k: (w * (.2 + .55 * (i - late * k) / 40), h * (y + .03 * math.sin((i - late * k) / 6 + k)), .5)
                for y, k in ROWS if 0 <= i - late * k <= 40} for i in range(n + 1)])


def lines_painted(a, b):
    w, h = j.size_now
    return [j.changed(a, b, box=(int(w * .15), int(h * (y - .05)), int(w * .8), int(h * (y + .05)))) for y, _ in ROWS]


def undo(): return tap("Undo", exact=True) or tap("Undo (or tap")


def kids_brushes():
    """Kids with one brush of every kind of engine: four fingers, four lines, one Undo."""
    j.new_drawing()
    j.size_now = j.size()
    if not check(f.fingers_ready(), "the touch screen takes several fingers"):
        j.finish()
    drag(1, .5, 0)                  # the page is somebody's now
    mode("Kids")
    for name, shelf in (("Sable", "All"), ("Pencil", "All"), ("Round", "Watercolour"), ("Oil flat", "Oils"), ("Palette knife 2", "Oils"), ("Marker", "All"), ("Smudge", "All")):
        if not j.pick_brush(name, shelf):
            check(False, "%s is in the drawer" % name)
            shot("no_brush_" + name.replace(" ", "_"))
            tap("tap again for the brushes")
            time.sleep(2)
            say("INFO", "the drawer: %s" % "; ".join(m.desc.split(".")[0] for m in ui() if "Hold for its settings" in m.desc))
            shot("drawer")
            j.back()
            continue
        time.sleep(4)
        a = pixels()
        four_lines(late=5)
        b, still = pixels(), 0
        for _ in range(25):         # wet paint takes a slow emulator a while to lay, with long stops: three looks the same
            time.sleep(4)
            b, last = pixels(), b
            still = still + 1 if same(b, last) else 0
            if still == 3:
                break
        shot("kids_" + name.lower().replace(" ", "_"))
        each = lines_painted(a, b)
        check(all(e > .002 for e in each), "%s: four fingers, four lines (%s)" % (name, " ".join("%.1f%%" % (100 * e) for e in each)))
        undo()
        time.sleep(3)
        check(same(a, pixels(), .004), "%s: one Undo takes them all (%s left)" % (name, ink(a, pixels())))
        if name == "Marker":
            four_lines()            # stays, for the smudge to smear
            time.sleep(3)
            shot("before_smudge")
    j.crashes("kids")
    j.finish()


def walk():
    j.new_drawing()
    j.size_now = j.size()
    if not check(f.fingers_ready(), "the touch screen takes several fingers"):
        j.finish()
    blank = pixels()
    drag(1, .5, 0)
    one = pixels()
    check(not same(blank, one), "no pen yet: one finger paints (%s)" % ink(blank, one))
    hits = 0
    for _ in range(5):              # each time from the painted page, so a miss does not spoil the next
        finger_tap(2)
        time.sleep(1.5)                 # "Draw, or start from a photo" comes back slowly
        gone = same(blank, pixels())
        finger_tap(3)
        hits += gone and same(one, pixels())
    check(hits == 5, "two fingers tapping take it back and three put it again, %d times of 5" % hits)
    pen(.55, .6)
    pen(.65, .7)
    three = pixels()
    drag(1, .5, 0, at=hand(1, y=.3))
    check(same(three, pixels(), .002), "after a pen, one finger leaves no paint (%s)" % ink(three, pixels()))
    shot("draw")

    finger_tap(4)
    shot("hidden")
    check(not find("Undo (or tap", ui()), "four fingers tapping hide the buttons")
    finger_tap(4)
    check(bool(find("Undo (or tap", ui())), "and bring them back")

    before = pixels()
    drag(4, -.2, 0, picture="history_drag")
    back = pixels()
    check(not same(before, back), "four fingers to the left go back in time (%s)" % ink(before, back))
    drag(4, .22, 0)
    check(same(before, pixels(), .002), "and to the right come forward again (%s left)" % ink(before, pixels()))
    drag(4, 0, -.12, picture="size_drag")
    check(j.in_jb(), "four fingers up change the brush")

    a = pixels()
    drag(2, .1, .08)
    check(not same(a, pixels()), "two fingers move the page")
    drag(2, -.1, -.08)

    mode("Present")
    check(words("Present is on"), "it says Present is on")
    shot("present")
    a = pixels()
    drag(1, .15, .1)
    check(not same(a, pixels()), "Present: one finger moves the page")
    drag(1, -.15, -.1)
    time.sleep(6)
    w, h = j.size_now
    c, r = (w * .5, h * .5), w * .22
    f.fingers([{0: (c[0] - r * math.cos(t), c[1] - r * math.sin(t), .5), 1: (c[0] + r * math.cos(t), c[1] + r * math.sin(t), .5)}
               for t in [i * .04 for i in range(26)]])
    ok = words("keeps the page from")
    shot("locked")
    check(ok, "a twist on a locked page says so")
    check(tap("Let it turn"), "and offers the way out")

    mode("Kids")
    time.sleep(6)
    shot("kids")
    a = pixels()
    four_lines()
    time.sleep(3)
    b = pixels()
    shot("four_fingers_painting")
    each = lines_painted(a, b)
    check(all(e > .002 for e in each), "Kids: four fingers paint four lines at once (%s)" % " ".join("%.1f%%" % (100 * e) for e in each))
    undo()
    time.sleep(2)
    check(same(a, pixels(), .002), "one Undo takes them all (%s left)" % ink(a, pixels()))
    tap("Every finger paints. Hold")
    check(words("To leave Kids, hold"), "a tap on the Kids button says how to leave")
    check(bool(find("Every finger paints. Hold", ui())), "a tap does not leave Kids")
    mode("Draw")
    j.back()
    check(bool(find("Every finger paints. Hold", ui())), "nor does a tap on Draw")
    n = find("Every finger paints. Hold", ui())
    if n:
        j.swipe(n.cx, n.cy, n.cx, n.cy, 2600)
    time.sleep(1.5)
    shot("left_kids")
    check(not find("Every finger paints. Hold", ui()), "holding it for two seconds does")
    j.crashes("fingers")
    j.finish()


if __name__ == "__main__":
    kids_brushes() if "kids" in sys.argv else walk()
