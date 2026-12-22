"""Measure the loose pieces through the whole loop: does the picture's edge cut one, does one lie on another,
does a big one lie on the strip.

    python check.py            both timings, 190 steps of the loop each; exit 1 if anything is over its limit

A piece counts once it is over a third of its size (smaller, it is a speck on its way into the mouth, where
it is meant to cross the strip). Needs skia-python and numpy.
"""
import sys

import numpy as np
import skia

import film
from render import to_skia

PX, PAD, STEPS = 2, 24, 190


def mask(path_data):
    w, h = film.size()
    surface = skia.Surface(int(w * PX) + 2 * PAD, int(h * PX) + 2 * PAD)
    c = surface.getCanvas()
    c.clear(0xFF000000)
    c.translate(PAD, PAD)
    c.scale(PX, PX)
    c.drawPath(to_skia(path_data), skia.Paint(AntiAlias=False, Color=0xFFFFFFFF))
    return surface.makeImageSnapshot().toarray(colorType=skia.kRGBA_8888_ColorType)[:, :, 0] > 127


def main():
    strip = mask(film.strip(film.out_m()))
    inside = np.zeros_like(strip)
    inside[PAD + 2:-PAD - 2, PAD + 2:-PAD - 2] = True          # a unit clear of the picture's edge
    bad = 0
    for name, (model, _) in film.LOOKS.items():
        worst = dict(edge=(0, 0, ''), pair=(0, 0, ''), strip=(0, 0, ''))
        for i in range(STEPS):
            t = i / STEPS
            got = []
            for piece in film.PIECES:
                x, y, sx, sy, deg = model.piece_now(piece, t)
                if sx <= 0.001:
                    continue
                ux, uy = film.units(x, y)
                m = mask(film.piece_d(piece[0], film.mul(film.mat((sx, sy), 0, (ux, uy)), film.mat(deg=deg))))
                got.append((piece[0], sx, m))
                out = int((m & ~inside).sum())
                if out > worst['edge'][0]:
                    worst['edge'] = (out, t, piece[0])
                if sx > 0.34:
                    on = int((m & strip).sum())
                    if on > worst['strip'][0]:
                        worst['strip'] = (on, t, piece[0])
            for a in range(len(got)):
                for b in range(a + 1, len(got)):
                    if got[a][1] > 0.34 and got[b][1] > 0.34:
                        on = int((got[a][2] & got[b][2]).sum())
                        if on > worst['pair'][0]:
                            worst['pair'] = (on, t, got[a][0] + ' on ' + got[b][0])
        for what, (n, t, who) in worst.items():
            print('%-6s %-5s worst %5d px at t=%.3f %s' % (name, what, n, t, who))
            bad += n
    print('clean' if not bad else 'NOT clean')
    return 1 if bad else 0


if __name__ == '__main__':
    sys.exit(main())
