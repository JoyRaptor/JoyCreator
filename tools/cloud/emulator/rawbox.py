"""STU-4 looks: read `adb exec-out screencap` (raw RGBA, no compression).

  rawbox.py shot.raw R G B tol [y0 y1]      -> "x0 y0 x1 y1 count" of the pixels within tol of the colour (2 px stride), or "none"
  rawbox.py shot.raw contrast X0 Y0 X1 Y1   -> "ratio fillRGB inkRGB": WCAG contrast of the text ink against the fill of a chip
                                               (fill = the pixel 8 px in from the left edge at mid height; ink = the pixel in the box
                                               farthest in luminance from the fill)
"""
import struct
import sys


def lum(c):
    def f(v):
        v /= 255.0
        return v / 12.92 if v <= 0.03928 else ((v + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])


def main():
    path = sys.argv[1]
    data = open(path, "rb").read()
    w, h, _fmt = struct.unpack("<III", data[:12])
    head = len(data) - w * h * 4
    if head < 12 or head > 64:
        print("none")
        return

    def px(x, y):
        o = head + (y * w + x) * 4
        return (data[o], data[o + 1], data[o + 2])

    if sys.argv[2] == "contrast":
        x0, y0, x1, y1 = (int(v) for v in sys.argv[3:7])
        fill = px(x0 + 8, (y0 + y1) // 2)
        lf = lum(fill)
        best, bd = fill, -1.0
        for y in range(y0 + 4, y1 - 4):
            for x in range(x0 + 8, x1 - 8):
                c = px(x, y)
                d = abs(lum(c) - lf)
                if d > bd:
                    best, bd = c, d
        a, b = lf, lum(best)
        ratio = (max(a, b) + 0.05) / (min(a, b) + 0.05)
        print("%.2f %d,%d,%d %d,%d,%d" % (ratio, fill[0], fill[1], fill[2], best[0], best[1], best[2]))
        return
    want = tuple(int(v) for v in sys.argv[2:5])
    tol = int(sys.argv[5])
    y0 = int(sys.argv[6]) if len(sys.argv) > 6 else 0
    y1 = min(h, int(sys.argv[7])) if len(sys.argv) > 7 else h
    bx0 = by0 = 10 ** 9
    bx1 = by1 = -1
    n = 0
    for y in range(y0, y1, 2):
        for x in range(0, w, 2):
            c = px(x, y)
            if abs(c[0] - want[0]) <= tol and abs(c[1] - want[1]) <= tol and abs(c[2] - want[2]) <= tol:
                n += 1
                if x < bx0: bx0 = x
                if x > bx1: bx1 = x
                if y < by0: by0 = y
                if y > by1: by1 = y
    print("none" if n == 0 else "%d %d %d %d %d" % (bx0, by0, bx1, by1, n))


main()
