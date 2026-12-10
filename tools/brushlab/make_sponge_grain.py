"""SET-b (12-10): the sponge tip texture, joybrush/assets/grain/sponge_256.png.

A seamless 256 x 256 grey height map like cloud_256.png (RED = height, 0..255): rounded open pores of mixed
sizes (tileable Worley cells, nearest-centre distance), so a dab of the Sponge brush leaves the honeycomb a
real sea sponge prints. Deterministic: the same seed writes the same bytes.

    python -B tools/brushlab/make_sponge_grain.py [out.png]
"""
import sys

import numpy as np
from PIL import Image

SIZE = 256
SEED = 20261210


def worley(size, cells, rng):
    """Distance to the nearest cell centre, tiled: centres are repeated one tile around, so the edges meet."""
    pts = rng.random((cells, 2)) * size
    radius = 0.55 + rng.random(cells) * 0.9           # mixed pore sizes
    yy, xx = np.mgrid[0:size, 0:size].astype(np.float64)
    best = np.full((size, size), np.inf)
    for ox in (-size, 0, size):
        for oy in (-size, 0, size):
            for (px, py), r in zip(pts, radius):
                d = np.hypot(xx - (px + ox), yy - (py + oy)) / r
                np.minimum(best, d, out=best)
    return best


def main(out):
    rng = np.random.default_rng(SEED)
    big = worley(SIZE, 70, rng)
    fine = worley(SIZE, 260, rng)
    spacing = SIZE / np.sqrt(70)
    # Pores: low height near a centre (paint does not reach), solid walls between them.
    pores = np.clip(big / (spacing * 0.42), 0, 1) ** 1.6
    grit = np.clip(fine / (SIZE / np.sqrt(260) * 0.5), 0, 1) ** 1.2
    h = 0.78 * pores + 0.22 * grit
    h = (h - h.min()) / (h.max() - h.min())
    Image.fromarray(np.round(h * 255).astype(np.uint8), mode="L").save(out, optimize=True)
    print(out, "mean", round(float(h.mean() * 255), 1))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "joybrush/assets/grain/sponge_256.png")
