#!/usr/bin/env python3
"""Check that Joybot's frame-aligned animations stay steady, measured on the pictures the app ships.

For each pair of loop frames shown one after the other (round the loop), find the whole-pixel slide that best
puts the second on the first by least difference (the owner's "maximum black" method). A steady loop measures
about 1 px on average; 5 px or more frame to frame at 8 fps is seen as a jerk (JOYBOT_ANIMATION_PRINCIPLES 2.1).

Only the animations aligned frame by frame are held to this (idle since sheet v5, and the sheet v6 sets);
the owner's own hand alignments and posed sets (a screen held over his head) are his and are not checked here.

    python tools/joybot/check_steady.py                 # the shipped assets/joybot
    python tools/joybot/check_steady.py <folder>        # another packed folder (acts.json + webp)

Needs Pillow and numpy. Exit 1 if any checked loop is jerky.
"""
import json
import os
import sys

import numpy as np
from PIL import Image

STEADY = ["idle", "excited-wave", "presenting-player", "organizing-files"]
MEAN_PX = 2.0     # average step round the loop
MAX_PX = 4.5      # biggest single step
RANGE = 12


def frames(folder, act):
    im = Image.open(os.path.join(folder, act["file"])).convert("RGBA")
    a = np.asarray(im).astype(np.float32) / 255.0
    cell = im.width // act["cols"]
    out = []
    for k in range(act["count"]):
        r, c = divmod(k, act["cols"])
        f = a[r * cell:(r + 1) * cell, c * cell:(c + 1) * cell]
        out.append(f[..., :3] * f[..., 3:4])   # over black, as difference mode sees it
    return out


def slide(ref, img):
    """The (dx, dy) that leaves the least difference when img is moved onto ref."""
    n = ref.shape[0]
    p = RANGE
    big = np.zeros((n + 2 * p, n + 2 * p, 3), np.float32)
    big[p:p + n, p:p + n] = img
    best = None
    for dy in range(-p, p + 1):
        for dx in range(-p, p + 1):
            w = big[p - dy:p - dy + n, p - dx:p - dx + n]
            e = float(np.abs(w - ref).sum())
            if best is None or e < best[0]:
                best = (e, dx, dy)
    return best[1], best[2]


def steps(fr, loop):
    seq = [loop[0]] + [b for a, b in zip(loop, loop[1:]) if b != a]
    if len(seq) > 2 and seq[-1] == seq[0]:
        seq = seq[:-1]
    out = []
    for a, b in zip(seq, seq[1:] + seq[:1]):
        dx, dy = slide(fr[a], fr[b])
        out.append((dx * dx + dy * dy) ** 0.5)
    return out


def main():
    repo = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
    folder = sys.argv[1] if len(sys.argv) > 1 else os.path.join(repo, "app", "src", "main", "assets", "joybot")
    doc = json.load(open(os.path.join(folder, "acts.json"), encoding="utf-8"))
    acts = {a["name"]: a for a in doc["acts"]}
    failed = 0
    for name in STEADY:
        a = acts.get(name)
        if a is None:
            print(f"FAIL {name}: not packed")
            failed += 1
            continue
        s = steps(frames(folder, a), a["loop"])
        mean, worst = float(np.mean(s)), float(max(s))
        ok = mean <= MEAN_PX and worst <= MAX_PX
        failed += 0 if ok else 1
        print(f"{'ok  ' if ok else 'FAIL'} {name}: {mean:.2f} px on average, {worst:.2f} at most "
              f"(limits {MEAN_PX}, {MAX_PX}); steps {[round(x, 1) for x in s]}")
    print(f"{len(STEADY)} checked, {failed} failed")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
