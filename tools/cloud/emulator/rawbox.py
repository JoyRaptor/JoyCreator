"""STU-4d: where is a colour on the screen? Reads `adb exec-out screencap` (raw RGBA, no compression) and prints the box
of the pixels within tol of the colour.

  rawbox.py shot.raw R G B tol [y0 y1]    -> "x0 y0 x1 y1 count" (a pixel is counted at a 2 px stride), or "none"
"""
import struct
import sys


def main():
    path = sys.argv[1]
    want = tuple(int(v) for v in sys.argv[2:5])
    tol = int(sys.argv[5])
    data = open(path, "rb").read()
    w, h, _fmt = struct.unpack("<III", data[:12])
    head = len(data) - w * h * 4
    if head < 12 or head > 64:
        print("none")
        return
    y0 = int(sys.argv[6]) if len(sys.argv) > 6 else 0
    y1 = min(h, int(sys.argv[7])) if len(sys.argv) > 7 else h
    bx0 = by0 = 10 ** 9
    bx1 = by1 = -1
    n = 0
    for y in range(y0, y1, 2):
        row = head + y * w * 4
        for x in range(0, w, 2):
            o = row + x * 4
            if abs(data[o] - want[0]) <= tol and abs(data[o + 1] - want[1]) <= tol and abs(data[o + 2] - want[2]) <= tol:
                n += 1
                if x < bx0: bx0 = x
                if x > bx1: bx1 = x
                if y < by0: by0 = y
                if y > by1: by1 = y
    print("none" if n == 0 else "%d %d %d %d %d" % (bx0, by0, bx1, by1, n))


main()
