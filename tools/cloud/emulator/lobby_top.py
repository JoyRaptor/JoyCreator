"""The lobby's top, from its picture: the buttons stand clear of the logo, and the names of the rooms fade out at the edge.

  python tools/cloud/emulator/lobby_top.py <picture of the lobby>...

Before 12-25 the buttons lay on the logo in Arabic, and the fade was the wrong way round in every language: the next name
went dark in its middle and came back at full strength, cut by the edge."""
import sys

from PIL import Image

bad = 0
for path in sys.argv[1:]:
    im = Image.open(path).convert("RGB")
    w, h = im.size

    def joybot(x0, x1):
        """Points of his button's own purple."""
        return sum(1 for y in range(int(h * .03), int(h * .065), 2) for x in range(int(w * x0), int(w * x1), 2)
                   for r, g, b in [im.getpixel((x, y))] if 100 < r < 185 and 40 < g < 80 and b > 215)

    left, right = joybot(0, .1), joybot(.88, 1)
    edge = max(max(im.getpixel((x, y))) for y in range(int(h * .1), int(h * .13)) for x in range(w - 8, w))
    for ok, what in ((right > 100 and left < 50, "the buttons are clear of the logo (his purple: %d left, %d right)" % (left, right)),
                     (edge < 30, "the names fade out at the edge (brightest there: %d of 255)" % edge)):
        bad |= not ok
        print("%s %s: %s" % ("PASS" if ok else "FAIL", path.replace("\\", "/").split("/")[-2], what))
sys.exit(bad)
