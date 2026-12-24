"""The tablet picture of Topps without the four grab rings the room draws on hands and feet: for the store banner only.

  python -B tools/show/topps_stage.py <tablet_avatar.png> <topps_stage.png>      circles as measured on that 1920 x 1080 picture
"""
import math
import sys

from PIL import Image

RINGS = ((507, 733), (612, 747), (550, 798), (644, 817))


def main(src, dst):
    im = Image.open(src).convert("RGB")
    was = im.copy()
    for cx, cy in RINGS:
        for y in range(cy - 26, cy + 27):
            for x in range(cx - 26, cx + 27):
                d = math.hypot(x - cx, y - cy)
                if not 13 <= d <= 21:
                    continue
                ux, uy = (x - cx) / d, (y - cy) / d
                a, b = (was.getpixel((round(cx + ux * r), round(cy + uy * r))) for r in (11.5, 22.5))
                t = (d - 11.5) / 11
                here, mix = was.getpixel((x, y)), tuple(round(p + (q - p) * t) for p, q in zip(a, b))
                if sum(here) > sum(mix) + 24:      # only where the ring lightens the paint
                    im.putpixel((x, y), mix)
    im.save(dst)


main(*sys.argv[1:])
