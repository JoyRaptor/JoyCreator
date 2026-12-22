"""Find where each loose piece should first appear (film.SPAWN).

    python spawn.py        prints the SPAWN table to paste into film.py

A piece's run is fixed at both ends (it rests where the owner drew it, it ends in the mouth); where it
appears is free. This tries spots across the open left of the picture and keeps, piece by piece, the one
where over a whole loop the pieces overlap each other least, stay inside the picture, keep clear of the
strip until they reach its mouth, and do not swing wide.
"""
import math

import film

STEPS = 96


def radius(name):
    return 0.40 * math.hypot(*film.T[name]['box'])


def cost(model):
    x0, y0, w, h = film.VIEW
    total = 0.0
    for i in range(STEPS):
        t = i / STEPS
        now = []
        for piece in film.PIECES:
            u = (piece[2] + t) % 1.0
            x, y, sx, sy, _ = model.at(piece, u)
            r = radius(piece[0]) * max(sx, sy)
            now.append((x, y, r, u))
            edge = min(x - x0, x0 + w - x, y - y0, y0 + h - y) - r - 4
            if edge < 0:
                total += 4 * edge * edge
            if u < 0.86 and x + r > 452:                      # the strip's flare: only the mouth is open
                total += 4 * (x + r - 452) ** 2
        for a in range(len(now)):
            for b in range(a + 1, len(now)):
                gap = math.hypot(now[a][0] - now[b][0], now[a][1] - now[b][1]) - now[a][2] - now[b][2] - 6
                if gap < 0:
                    total += gap * gap
    for piece in film.PIECES:
        _, bulge = model.run(piece)
        total += 0.6 * STEPS * max(0.0, math.hypot(*bulge) - 60) ** 2 / 10
    return total


def main():
    model = film.Model()
    x0, y0, w, h = film.VIEW
    spots = [(x, y) for x in range(int(x0) + 40, 440, 14) for y in range(int(y0) + 40, int(y0 + h) - 40, 14)]
    for name, _, _, _, _ in film.PIECES:
        film.SPAWN.pop(name, None)
    best = cost(model)
    for sweep in range(3):
        for piece in film.PIECES:
            name = piece[0]
            keep = film.SPAWN.get(name)
            for s in spots:
                film.SPAWN[name] = s
                c = cost(model)
                if c < best:
                    best, keep = c, s
            if keep is None:
                film.SPAWN.pop(name, None)
            else:
                film.SPAWN[name] = keep
        print('sweep', sweep, 'cost', round(best))
    print('SPAWN =', film.SPAWN)


if __name__ == '__main__':
    main()
