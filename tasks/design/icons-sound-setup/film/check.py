"""Measure the loose pieces through the whole loop.

    python check.py            both timings, 190 steps of the loop each; exit 1 if anything is over its limit

What must be nothing:
  edge    a piece cut by the picture's edge
  pair    two resting pieces lying on each other
  crowd   more than one piece on the move at once
  bare    a moving piece lying on another piece, or on the strip before it reaches the lip, without its
          knock-out line (the gap of ground round its edge) at least LINE wide. With the line it is allowed:
          it passes in front. At the lip the line closes on purpose as the piece is squashed in.
It also prints how much crossing there is (the most a moving piece covers of another), for choosing paths.
Needs skia-python and numpy.
"""
import sys

import numpy as np
import skia

import film
from render import to_skia

PX, PAD, STEPS = 2, 24, 190
LINE = 1.5          # drawable units; the line is film.GAP at full width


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
    run = film.GO * (1 - film.SQUEEZE)
    for name, (model, _) in film.LOOKS.items():
        worst = dict(edge=(0, 0, ''), pair=(0, 0, ''), crowd=(0, 0, ''), bare=(0, 0, ''))
        crossing = (0, 0, '')
        for i in range(STEPS):
            t = i / STEPS
            rest, moved = [], []
            for piece in film.PIECES:
                x, y, sx, sy, deg, gap = model.piece_now(piece, t)
                if sx <= 0.002 or sy <= 0.002:
                    continue
                ux, uy = film.units(x, y)
                m = mask(film.piece_d(piece[0], film.mul(film.mat((sx, sy), 0, (ux, uy)), film.mat(deg=deg))))
                out = int((m & ~inside).sum())
                if out > worst['edge'][0]:
                    worst['edge'] = (out, t, piece[0])
                if model.moving(piece, t):
                    moved.append((piece[0], m, gap, (t - piece[2]) % 1.0 >= run))
                else:
                    rest.append((piece[0], m))
            if len(moved) - 1 > worst['crowd'][0]:
                worst['crowd'] = (len(moved) - 1, t, ' and '.join(x[0] for x in moved))
            for a in range(len(rest)):
                for b in range(a + 1, len(rest)):
                    on = int((rest[a][1] & rest[b][1]).sum())
                    if on > worst['pair'][0]:
                        worst['pair'] = (on, t, rest[a][0] + ' on ' + rest[b][0])
            for who, m, gap, at_lip in moved:
                for other, o in rest:
                    on = int((m & o).sum())
                    if on > crossing[0]:
                        crossing = (on, t, who + ' in front of ' + other)
                    if on and gap < LINE and on > worst['bare'][0]:
                        worst['bare'] = (on, t, who + ' on ' + other + ', line %.2f' % gap)
                on = int((m & strip).sum())
                if on and gap < LINE and not at_lip and on > worst['bare'][0]:
                    worst['bare'] = (on, t, who + ' on the strip, line %.2f' % gap)
        for what, (n, t, who) in worst.items():
            print('%-6s %-5s worst %5d at t=%.3f %s' % (name, what, n, t, who))
            bad += n
        print('%-6s most crossing, with the line: %d px at t=%.3f %s' % ((name,) + crossing))
    print('clean' if not bad else 'NOT clean')
    return 1 if bad else 0


if __name__ == '__main__':
    sys.exit(main())
