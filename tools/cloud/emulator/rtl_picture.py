"""Does Studio's picture look the same right to left as left to right? The film is the film in every language.

  python tools/cloud/emulator/rtl_picture.py <lang_long_studio_drawers folder> <lang_rtl_studio_drawers folder>

Finds the white words of the test film's titles in 001_editor.png and says how far their middle is from the red film's.
Before 12-25 a title stood 67 of 280 pixels too far right in Arabic."""
import sys

from PIL import Image


def middles(folder):
    im = Image.open(folder + "/001_editor.png").convert("RGB")
    w, h = im.size
    red, first = [], []
    for y in range(int(h * 0.09), int(h * 0.55), 2):
        row = [im.getpixel((x, y)) for x in range(0, w, 2)]
        film = [i for i, (r, g, b) in enumerate(row) if r > 180 and 20 < g < 60 and 20 < b < 60]
        if len(film) < 20:
            continue
        red += film
        # the first title only: the second is wider than the film on purpose
        if h * 0.14 < y < h * 0.21:
            first += [i for i, p in enumerate(row) if min(p) > 235]
    if not red or not first:
        sys.exit("no film or no title in " + folder)
    return (min(first) + max(first)) / (w / 2) / 2 - (min(red) + max(red)) / (w / 2) / 2


a, b = middles(sys.argv[1]), middles(sys.argv[2])
bad = abs(a - b) > 0.02
print("%s the title's middle from the film's middle: %.3f left to right, %.3f right to left (of the screen's width)" % ("FAIL" if bad else "PASS", a, b))
sys.exit(bad)
