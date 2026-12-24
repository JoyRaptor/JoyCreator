"""JoyBrush on wide screens: a phone held sideways and a tablet both ways round, by thumb and with a pen.

  python3 jbwide.py <walk>      side, side_pen (phone profile); tab, tab_pen, tab_up (tablet profile). Uses jbout.py.

Every door is opened, pictured and left with Back. On top of jbout's checks (no label, off the screen, overlap) it says
which buttons sit too close for a thumb, and how much of the page a panel leaves free. In the pen walks every tap and
stroke is a real pen on the touch screen, not `input tap`.
"""
import re
import sys
import time

import jbfirst as f
import jbout as j
from jbout import back, check, find, in_jb, say, sh, shot, step, stroke, tap, turn, ui

THUMB = 40      # dp from the middle of one button to the middle of the next


def screen():
    """The real density, and whether this device is naturally wide (the 10 inch tablet is)."""
    d = re.findall(r"(\d+)", sh("wm density"))
    j.DENSITY = int(d[-1]) / 160.0
    j.size_now = j.size()
    say("INFO", "screen %d x %d px, %d x %d dp" % (*j.size_now, j.size_now[0] / j.DENSITY, j.size_now[1] / j.DENSITY))


def pen_xy(x, y):
    """Screen to touch panel: the panel does not turn with the picture."""
    w, h = j.size_now
    return (h - y, x) if j.side_now == 1 else (x, y)


def pen(points, ms=10):
    w, h = j.size_now
    pts = [pen_xy(x, y) for x, y in points]
    if j.side_now == 1:
        j.size_now = (h, w)
    try:
        f.fingers([{0: (x, y, .6)} for x, y in pts], tool=1)
    finally:
        j.size_now = (w, h)


def pen_tap(x, y): pen([(x, y)] * 4)


def pen_swipe(x0, y0, x1, y1, ms=400):
    n = max(8, int(ms / 20))
    pen([(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n) for i in range(n + 1)])


def use_pen():
    if not check(f.fingers_ready(), "the touch screen takes a pen"):
        j.finish()
    j.tap_xy, j.swipe = pen_tap, pen_swipe


def leaves(nodes):
    out = [n for n in nodes if n.pkg == j.PKG and (n.click or n.long) and n.on and n.b[2] > n.b[0] and n.b[3] > n.b[1]]
    return [n for n in out if not any(n in m.parents for m in out)]


def close(where, nodes):
    b = leaves(nodes)
    for i, a in enumerate(b):
        for c in b[i + 1:]:
            dx, dy = abs(a.cx - c.cx) / j.DENSITY, abs(a.cy - c.cy) / j.DENSITY
            if max(dx, dy) < THUMB:
                k = ("close", a.words()[:30], c.words()[:30])
                if k not in j.seen_faults:
                    j.seen_faults.add(k)
                    say("LOOK", "[%s] close: %s %s and %s %s, %d dp apart" % (where, a.words()[:50], a.b, c.words()[:50], c.b, max(dx, dy)))


def door(name, acts):
    if not all([j.do(a) for a in acts]):
        say("FAIL", "%s: its button was not found" % name)
        shot(name + "_missing")
    if "drawer" in name:
        time.sleep(12)                  # the real brush pictures, not their stand-ins
    close(name, step(name))
    back()
    if not in_jb():
        # nothing was open: that door only shows or hides the layers, or a system picker took the first Back
        if name not in ("Layers off and on", "Pin"):
            say("FAIL", "%s: Back left JoyBrush instead of closing it" % name)
        j.reopen(False)
    elif not find("tap again for the brushes"):
        say("INFO", "%s: one Back does not bring the strip back" % name)
        step(name + " after Back")
        back()
        if not in_jb():
            j.reopen(False)


def inside(where):
    """Everything open is wholly on the screen, and Back still closes it without leaving."""
    nodes = step(where, look=True)
    w, h = j.size_now
    off = [n for n in leaves(nodes) if n.b[2] > w or n.b[3] > h or n.b[0] < 0 or n.b[1] < 0]
    check(not off, "%s: every button is on the screen%s" % (where, "; not: " + off[0].words()[:60] if off else ""))
    return nodes


def turns(side):
    """The phone turns with something open: it stays on the screen, and Back closes it and nothing else."""
    for name, act, word in (("Tools menu", "tap:boards, rulers and guides", "Image board"), ("Brush settings", "hold:tap again for the brushes", "Put every slider back"),
                            ("Joybot menu", "tap:ask it to add layers", "Ask Joybot")):
        if not check(j.do(act), "%s opens" % name):
            continue
        for s in (1 - side, side):
            turn(s)
            nodes = inside("%s turned %d" % (name, s))
            check(bool(find(word, nodes)), "%s is still there after the turn" % name)
        back()
        if not check(in_jb(), "%s: Back after a turn stays in JoyBrush" % name):
            j.reopen(False)


def walk(side=0, with_pen=False):
    j.new_drawing()
    turn(side)
    screen()
    if with_pen:
        use_pen()
    got = 100 * j.ink_from(lambda: stroke(.1, .2, .9, .4), wait=6)
    if got <= .02:
        shot("stroke_missed.png")
        got = 100 * j.ink_from(lambda: stroke(.1, .2, .9, .4), wait=6)
        say("INFO", "the first stroke left nothing; the same stroke again: %.2f %%" % got)
    check(got > .02, "a %s stroke paints where it is drawn (%.2f %%)" % ("pen" if with_pen else "finger", got))
    close("page", step("page", look=True))
    for name, acts in j.DOORS:
        if name in ("Brush drawer", "Layer options"):
            continue                    # their second tap closes them when the brush or the layer is in hand already
        door(name, acts)
    door("Brush drawer", ["tap:tap again for the brushes"] + ([] if find("Done: put the brushes away") else ["tap:tap again for the brushes"]))
    n = j.layer_menu()
    if check(bool(find("Delete layer", n) or find("Make a copy of this layer", n)), "the layer's options open"):
        close("Layer options", step("Layer options", look=True))
        back()
    # the standing panels: the brushes, then the settings beside them
    if tap("tap again for the brushes") and not find("Done: put the brushes away"):
        tap("tap again for the brushes")
    if check(bool(find("Done: put the brushes away")), "the standing brush panel opens"):
        j.do("hold:tap again for the brushes")
        close("Both panels", inside("Both panels"))
        back()
        check(in_jb() and bool(find("Done: put the brushes away")), "Back closes the settings first")
        back()
        n = ui()
        check(in_jb() and not find("Done: put the brushes away", n), "Back closes the brushes next, and JoyBrush stays")
        if not in_jb():
            j.reopen(False)
    turn(0 if side else 1)
    step("turned", look=True)
    turn(side)
    step("turned back", look=True)


WALKS = {
    "turns": lambda: (j.new_drawing(), turn(1), screen(), turns(1)),
    "side": lambda: walk(1), "side_pen": lambda: walk(1, True),
    "tab": lambda: walk(0), "tab_pen": lambda: walk(0, True), "tab_up": lambda: walk(1),
}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        WALKS[sys.argv[1]]()
    except SystemExit:
        raise
    except Exception as e:
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
