"""DAY-7: an arrow in one stroke, held at its end, becomes a clean arrow; lifted at once it stays as drawn.

  Its head is drawn uneven on purpose, the upper side much longer than the lower. The held one comes out even; one Undo gives
  the hand-drawn stroke back.
"""
import sys
import time

import jbfirst as f
import jbmess as m
import jbout as j
from jbout import check, pixels, say, sh, step, tap

PATH = [(.25, .45), (.75, .45), (.64, .405), (.752, .452), (.69, .47)]      # tail, tip, up, tip again, down: shares of the screen


def draw(hold):
    w, h = j.size_now
    frames = []
    for (x0, y0), (x1, y1) in zip(PATH, PATH[1:]):
        n = max(5, int(24 * abs(x1 - x0) / .5))
        frames += [{0: (w * (x0 + (x1 - x0) * i / n), h * (y0 + (y1 - y0) * i / n), .5)} for i in range(n)]
    last = {0: (w * PATH[-1][0], h * PATH[-1][1], .5)}
    f.fingers(frames + [last] * (220 if hold else 1))
    time.sleep(4)


def ink():
    """How far the ink reaches above and below the shaft, in px, and how wide it is."""
    w, h, d = pixels()
    xs, ys, shaft = [], [], []
    for y in range(int(h * .36), int(h * .54), 2):
        for x in range(int(w * .2), int(w * .82), 2):
            o = (y * w + x) * 4
            if d[o] + d[o + 1] + d[o + 2] < 240:
                xs.append(x)
                ys.append(y)
                if x < w * .5:
                    shaft.append(y)
    if len(shaft) < 20:
        return None
    mid = sum(shaft) / len(shaft)
    return mid - min(ys), max(ys) - mid, max(xs) - min(xs)


def main():
    j.new_drawing()
    if not check(f.fingers_ready(), "the touch screen can be driven"):
        return
    m.ink()
    draw(False)
    step("lifted at once", look=True)
    rough = ink()
    say("INFO", "as drawn: %s" % (rough,))
    check(rough and rough[0] - rough[1] > 25, "lifted at once the head stays uneven, as drawn")
    tap("Undo (or tap")
    time.sleep(3)
    draw(True)
    step("held at the end", look=True)
    clean = ink()
    say("INFO", "held: %s" % (clean,))
    check(clean and abs(clean[0] - clean[1]) < 10, "held at the end both sides of the head are alike")
    check(clean and rough and abs(clean[2] - rough[2]) < 60, "it is as long as it was drawn")
    tap("Undo (or tap")
    time.sleep(3)
    back = ink()
    say("INFO", "after one Undo: %s" % (back,))
    check(back and back[0] - back[1] > 25, "one Undo gives the hand-drawn arrow back")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
