"""SH2-g: turn a picture into the pen strokes JoyBrush paints it with (jb_bench painting, PaintingBench.kt).

Usage: python -B tools/show/plan_painting.py picture.png strokes.txt [preview.png] [--set oil|bristle]

Big strokes first over the whole canvas, then finer ones only where the paint so far is off, each one following the
shapes round it. The preview is only this script's guess; the real paint is JoyBrush's own.
"""
import random
import sys

import numpy as np
from PIL import Image, ImageDraw
from scipy.ndimage import gaussian_filter, sobel

#        brush, stroke width px, grid step, how far off before it is painted over, longest stroke in widths, pressure
SETS = {
    "oil": [("Oil flat", 92, .62, 0, 5, 70), ("Oil flat", 46, .8, 26, 6, 66), ("Filbert", 24, .9, 30, 7, 66),
            ("Oil round", 12, 1.1, 40, 9, 62)],
    "bristle": [("bristle", 92, .62, 0, 5, 75), ("bristle", 46, .75, 22, 6, 72), ("bristle", 24, .85, 26, 7, 72),
                ("bristle", 12, 1.0, 34, 9, 70), ("ink", 6, 1.3, 46, 14, 60)],
}


# FOCUS is the fox: middle and half size; finished further than the rest, the grass below it less. A lying picture is a tablet's.


def wet(c):
    """The colour to load so thick oil dries to c: its ridges catch the light, which greys darks and dulls brights (measured)."""
    c = np.asarray(c, float)
    k = max(0.0, 1 - c @ [.3, .59, .11] / 110)
    out = np.linalg.solve([[.879, -.006, .009], [-.174, .881, .023], [.05, -.052, .781]], c - [9.2, 44.1 * (1 - k), 17.9]) + k * np.array([16, 0, 42])
    return c + .85 * (out - c)


def main(src, out, preview=None, kind="oil"):
    random.seed(3)
    pic = Image.open(src).convert("RGB")
    W, FOCUS, GRASS = (1920, (580, 620, 420, 380), 900) if pic.width > pic.height else (1080, (540, 1470, 330, 330), 1620)
    H = round(W * pic.height / pic.width)
    ref = np.asarray(pic.resize((W, H), Image.LANCZOS)).astype(np.float32)
    sim = Image.new("RGB", (W, H), (255, 255, 255))
    lines, total = [], 0
    for brush, width, step, off, longest, press in SETS[kind]:
        soft = np.stack([gaussian_filter(ref[..., c], width * .22) for c in range(3)], -1)
        lum = soft @ np.array([.3, .59, .11], np.float32)
        gx, gy = sobel(lum, 1), sobel(lum, 0)
        s = width * .6                                       # the way the shapes run, smoothed as a direction, not an arrow
        jxx, jyy, jxy = (gaussian_filter(a, s) for a in (gx * gx, gy * gy, gx * gy))
        along = .5 * np.arctan2(2 * jxy, jxx - jyy) + np.pi / 2
        firm = np.sqrt((jxx - jyy) ** 2 + 4 * jxy ** 2) / (jxx + jyy + 1e-3)
        now = np.asarray(sim).astype(np.float32)
        err = np.sqrt(((soft - now) ** 2).sum(-1))
        if width < 40:
            yy, xx = np.mgrid[0:H, 0:W]
            fox = ((xx - FOCUS[0]) / FOCUS[2]) ** 2 + ((yy - FOCUS[1]) / FOCUS[3]) ** 2 < 1
            err *= np.where(fox, 1.7, np.where(yy > GRASS, .62, .85))
        g = max(4, int(width * step))
        spots = []
        for y in range(0, H, g):
            for x in range(0, W, g):
                box = err[y:y + g, x:x + g]
                if off and box.mean() < off:
                    continue
                j, i = np.unravel_index(int(box.argmax()), box.shape) if off else (random.randrange(box.shape[0]), random.randrange(box.shape[1]))
                spots.append((x + i, y + j))
        random.shuffle(spots)
        # like colours together, in loose bunches: a painter does not wash the brush for every stroke
        draw = ImageDraw.Draw(sim)
        last = None
        for x0, y0 in spots:
            col = soft[y0, x0]
            def walk(sign):
                x, y, pts, was = float(x0), float(y0), [], None
                for _ in range(int(longest * 2 * random.uniform(.5, 1) / 2)):
                    xi, yi = int(np.clip(x, 0, W - 1)), int(np.clip(y, 0, H - 1))
                    a = along[yi, xi] if firm[yi, xi] > .25 else (0.0 if was is None else np.arctan2(was[1], was[0]))
                    d = np.array([np.cos(a), np.sin(a)]) * sign
                    if was is not None:
                        d = d if d @ was >= 0 else -d
                        d = .55 * d + .45 * was
                    d /= np.linalg.norm(d) + 1e-6
                    x, y, was = x + d[0] * width * .5, y + d[1] * width * .5, d
                    if not (-width < x < W + width and -width < y < H + width):
                        break
                    xi, yi = int(np.clip(x, 0, W - 1)), int(np.clip(y, 0, H - 1))
                    if np.abs(soft[yi, xi] - col).sum() > 75:
                        break
                    pts.append((x, y))
                return pts
            pts = walk(-1)[::-1] + [(float(x0), float(y0))] + walk(1)
            if len(pts) < 2:
                pts = [(x0 - width * .3, y0), (x0 + width * .3, y0)]
            if random.random() < .5:
                pts.reverse()
            c = np.clip(col + random.uniform(-7, 7), 0, 255).astype(int)
            load = np.clip(wet(c), 0, 255).astype(int) if kind == "oil" else c
            head = "B %s|%d|%02x%02x%02x" % (brush, round(width * 1080 / W), *load)
            if head != last:
                lines.append(head)
                last = head
            n = len(pts)
            p = [int(press * (.72 + .28 * min(1, i / 2, (n - 1 - i) / 2 + .4))) for i in range(n)]
            lines.append("S " + " ".join("%d %d %d" % (round(px / W * 10000), round(py / H * 10000), q) for (px, py), q in zip(pts, p)))
            draw.line(pts, fill=tuple(int(v) for v in c), width=int(width * .9), joint="curve")
            total += 1
        lines.append("W 600")
        print(brush, width, len(spots))
    open(out, "w", newline="\n").write("\n".join(lines) + "\n")
    if preview:
        sim.save(preview)
    print("strokes", total)


if __name__ == "__main__":
    a = [x for x in sys.argv[1:] if not x.startswith("--")]
    kind = next((sys.argv[i + 1] for i, x in enumerate(sys.argv) if x == "--set"), "oil")
    a = [x for x in a if x != kind]
    main(a[0], a[1], a[2] if len(a) > 2 else None, kind)
