"""The small Rendering icon (ic_fx_rendering, 24-unit grid), cut down from the owner's sketch.

The same traced shapes as the big animation (traced.json), with only what still reads at 20 dp: the flared
mouth, two loose pieces, two frames, one piece already in the first frame. His sprocket holes are far too
small to survive at that size, so there are fewer and each is drawn bigger; nothing else is redrawn.
"""
import pathops

import film

T = film.T
BOX = (228.0, 122.0, 872.0, 632.0)      # the part of the sketch the icon shows
LIVE = 22.0                             # of the 24 units; one unit of air each side
PITCH = film.PITCH
FRAME_SQUASH = 0.82                     # frames a little shorter, so the two edge bands can hold bigger holes
HOLE_SIZE = 1.6
PIECES = [('square', (396, 350), 1.1, 0), ('star', (296, 462), 1.1, 0)]
IN_FRAME = ('drop', (-6, 2), 0.78)
MOUTH_KEEP = [(502, 304), (485, 473)]   # the two big gaps of the curl; the specks beside them go


def to_grid():
    s = LIVE / max(BOX[2] - BOX[0], BOX[3] - BOX[1])
    return (s, 0, 0, s, 12 - (BOX[0] + BOX[2]) / 2 * s, 12 - (BOX[1] + BOX[3]) / 2 * s)


def shape(curves, m):
    p = pathops.Path()
    for segs in curves:
        for s in segs:
            pts = [film.xf(q, m) for q in s[1:]]
            if s[0] == 'M':
                p.moveTo(*pts[0])
            elif s[0] == 'L':
                p.lineTo(*pts[0])
            else:
                p.cubicTo(*pts[0], *pts[1], *pts[2])
        p.close()
    return p


def path():
    g = to_grid()
    add = lambda a, b: pathops.op(a, b, pathops.PathOp.UNION)
    cut = lambda a, b: pathops.op(a, b, pathops.PathOp.DIFFERENCE)
    out = shape(T['solid'], g)
    for h in T['mouth']:
        if tuple(h['at']) in MOUTH_KEEP:
            out = cut(out, shape(h['d'], g))
    for k in (0, 1):
        at = (film.SLOT0 + PITCH * k, 408.0)
        out = cut(out, shape(T['frames'][k]['d'], film.mul(g, film.mat((1, FRAME_SQUASH * film.FRAME_SQUASH[k]), 0, at))))
    step = PITCH / 2
    x0, y0, slope = 548.0, 271.0, film.TOP_A[2]
    tops = [(x0, y0), (x0 + step, y0 + step * slope), (x0 + 2 * step, 304.0), (x0 + 3 * step, 304.0)]
    for i, at in enumerate(tops):
        src = T['top_a'][i] if i < 2 else T['top_b'][i]
        out = cut(out, shape(src['d'], film.mul(g, film.mat((HOLE_SIZE, HOLE_SIZE * 0.9), 0, at))))
    for i in range(4):
        out = cut(out, shape(T['bottom'][i + 1]['d'], film.mul(g, film.mat((HOLE_SIZE, HOLE_SIZE * 0.9), 0, (562.0 + step * i, 529.0)))))
    name, (dx, dy), size = IN_FRAME
    out = add(out, shape(T[name]['d'], film.mul(g, film.mat((size, size), 0, (film.SLOT0 + dx, 408.0 + dy)))))
    for name, at, size, tilt in PIECES:
        out = add(out, shape(T[name]['d'], film.mul(g, film.mat((size, size), tilt, at))))
    return out
