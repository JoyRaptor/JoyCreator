"""JoyBrush's papers in the Play build, where they come in a pack beside the app (SH1-c): three are chosen in turn and each must
be seen on the page; a plain white page before them says what "nothing" looks like. Emulator only, no debug door needed."""
import sys
import time

import jbout as j
from PIL import Image, ImageStat

PAPERS = ("White paper, gently handled", "Rice paper, tan", "Construction paper, blue")


def page(name):
    """How much the middle of the page varies, and its mean colour."""
    im = Image.open(j.shot(name)).convert("RGB")
    w, h = im.size
    s = ImageStat.Stat(im.crop((int(w * .3), int(h * .15), int(w * .7), int(h * .4))))
    return sum(s.stddev) / 3, tuple(round(c) for c in s.mean)


def pick(words):
    n = None
    for _ in range(9):
        all_ = j.ui()
        n = j.find(words, all_)
        if n and 0 < n.cx < j.size_now[0]:
            break
        row = [m for m in all_ if "paper" in m.text.lower() and m.text != "Paper"]
        if not row:
            return False
        j.swipe(int(j.size_now[0] * .85), row[0].cy - 90, int(j.size_now[0] * .15), row[0].cy - 90, 500)
        time.sleep(1.2)
    if not n:
        return False
    j.tap_xy(n.cx, n.cy - 60)
    time.sleep(6)
    return True


j.sh("am start -W -n " + j.JB)
time.sleep(12)
j.crashes("start")
j.do("layers:")
j.check(j.do("tap:tap to change"), "the paper sheet opens")
time.sleep(4)
flat, was = page("plain")
for name in PAPERS:
    if j.check(pick(name), "'%s' is in the sheet" % name):
        rough, colour = page(name)
        j.check(rough > flat + .8 or max(abs(a - b) for a, b in zip(colour, was)) > 12,
                "'%s' is seen on the page: varies %.2f (plain %.2f), colour %s (plain %s)" % (name, rough, flat, colour, was))
    j.crashes(name)
sys.exit(1 if j.counts["FAIL"] else 0)
