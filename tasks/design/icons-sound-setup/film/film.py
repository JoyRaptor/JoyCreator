"""The Rendering animation, built from the owner's sketch (traced.json, made by trace.py).

Every loose piece sways in the place he drew it, flies into the curling mouth of the film strip getting smaller,
and turns up inside the next frame while the strip slides right; a new piece grows where the old one was.
It loops without a jump.

One description of the motion (Model, hole_now) feeds two writers, so they cannot drift apart:
  java_art() the app's own data (RenderingFilmArt.java, drawn by RenderingFilmView)
  frame()    the picture at any moment as one outline (the still, and render.py's pictures and GIFs)
check.py measures every step of the loop: no piece cut by the picture's edge, none lying on another.

Everything is in the sketch's pixels until it is written out; VIEW says which part of the sketch shows.
How the parts move, cheaply: the strip is still; the frames slide behind a window in it whose ends are his own
curves; each sprocket hole rides its row whole, growing and shrinking at the ends; six pieces. Nothing morphs.
"""
import json
import math
import os

HERE = os.path.dirname(os.path.abspath(__file__))
T = json.load(open(os.path.join(HERE, 'traced.json')))

VIEW = (125, 70, 760, 570)     # x, y, width, height of the sketch shown (less wide than he drew it)
UNIT = 4.0                     # sketch pixels per drawable unit
PITCH = 162.0                  # one frame to the next
SLOTS = 6                      # frames in one loop: one for each loose piece
HOLE = PITCH / 3               # sprocket holes: three to a frame, as he drew them
SLOT0 = 600.0                  # middle of the first whole frame at rest
FRAME_Y = (405.0, 412.0, 410.0)
FRAME_SQUASH = (0.9, 1.0, 1.0)  # his first frame is taller than the lane the others run in
BOTTOM = (551.0, 531.0)
TOP_B = (701.0, 305.0)
TOP_A = (539.0, 267.0, 0.295)  # start and slope of the three holes that climb the flare
MOUTH = (492.0, 400.0)         # where pieces go in
GO = 0.07                      # the share of the loop a piece takes to fly from its place into the mouth
GROW = 0.08                    # and the next one takes to grow back where he drew it
# piece, where he drew it (nudged in from the edges we cropped), when in the loop it leaves (one for each
# frame that comes out, in the order the frames carry them), which way and how much it turns.
# Every piece stays in the place he gave it: it sways there, flies into the mouth getting smaller (so it is a
# speck by the time it crosses its neighbours), and a new one grows in the same place. Nothing enters from
# outside the picture and nothing rests on anything else; check.py measures both for every step of the loop.
PIECES = [('square', (404, 363), 0.01, 0.10), ('open_star', (316, 292), 0.177, -0.16),
          ('star', (324, 452), 0.343, 0.20), ('note', (203, 292), 0.51, -0.12),
          ('picture', (203, 510), 0.677, 0.14), ('bell', (297, 130), 0.843, -0.22)]
# What each piece looks like once it is in a frame: shape, size, tilt, nudge from the frame's middle.
MINI = dict(square=('square', 0.55, -8, (0, 0)), open_star=('open_star', 0.56, 6, (0, 2)), star=('star', 0.62, 10, (0, 0)),
            note=('note', 0.62, 0, (0, 0)), picture=('picture', 0.5, -6, (0, 0)), bell=('drop', 1.0, 0, (-30, 2)))


def f(v):
    s = '%.2f' % v
    return s.rstrip('0').rstrip('.') if '.' in s else s


def xf(pt, m):
    """m = (a, b, c, d, e, f): x' = a x + c y + e, y' = b x + d y + f."""
    return (m[0] * pt[0] + m[2] * pt[1] + m[4], m[1] * pt[0] + m[3] * pt[1] + m[5])


def mat(scale=(1, 1), deg=0.0, move=(0, 0)):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return (c * scale[0], s * scale[0], -s * scale[1], c * scale[1], move[0], move[1])


def out_m():
    """Sketch pixels -> drawable units."""
    return (1 / UNIT, 0, 0, 1 / UNIT, -VIEW[0] / UNIT, -VIEW[1] / UNIT)


def mul(m2, m1):
    """Apply m1, then m2."""
    a = xf((m1[0], m1[1]), (m2[0], m2[1], m2[2], m2[3], 0, 0))
    b = xf((m1[2], m1[3]), (m2[0], m2[1], m2[2], m2[3], 0, 0))
    e = xf((m1[4], m1[5]), m2)
    return (a[0], a[1], b[0], b[1], e[0], e[1])


def d(curves, m, reverse=False):
    """Traced curves -> path data under matrix m."""
    out = []
    for segs in curves:
        if reverse:
            pts = [segs[0][1]] + [s[-1] for s in segs[1:]]
            rev = [['M', pts[-1]]]
            for i in range(len(segs) - 1, 0, -1):
                s = segs[i]
                rev.append(['L', pts[i - 1]] if s[0] == 'L' else ['C', s[2], s[1], pts[i - 1]])
            segs = rev
        for s in segs:
            out.append(s[0] + ' '.join(f(v) for p in s[1:] for v in xf(p, m)))
        out.append('Z')
    return ''.join(out)


def poly(points, m):
    return 'M' + 'L'.join('%s %s' % tuple(f(v) for v in xf(p, m)) for p in points) + 'Z'


# ---- the still parts -------------------------------------------------------------------------------------------

def strip(m):
    return d(T['strip'], m)


def lane_flat(m):
    """The frames: [a sheet of ink, then every frame cut in it]. Joined and filled even-odd, that is the lane."""
    travel = PITCH * SLOTS
    out = [poly([(500 - travel - 200, 280), (900, 280), (900, 565), (500 - travel - 200, 565)], m)]
    for k in range(-SLOTS - 1, 2):
        i = k % 3
        out.append(d(T['frames'][i]['d'], mul(m, mat((1, FRAME_SQUASH[i]), 0, (SLOT0 + PITCH * k, FRAME_Y[i])))))
    return out


def minis(m):
    """The pieces as they sit in the frames. Frame -j carries piece j, so each turns up after it goes in."""
    out = []
    for k in range(-SLOTS - 1, 2):
        name = PIECES[(-k - 1) % SLOTS][0]
        shape, size, tilt, (dx, dy) = MINI[name]
        out.append(d(T[shape]['d'], mul(m, mat((size, size), tilt, (SLOT0 + PITCH * k + dx, FRAME_Y[k % 3] + dy)))))
    return ''.join(out)


# The sprocket holes. Each one rides its row whole: it grows from nothing where the row begins, runs along it and
# shrinks to nothing where it ends, so no edge ever cuts a hole into a sliver. A row is as long as a whole number
# of holes, and the strip moves a whole number of holes in a loop, so the loop joins itself.
#   row: the line it follows, where the first hole sits at rest (along the line), the holes in it, his shapes,
#   and the slope each shape was drawn on.
RAMP = 0.62 * HOLE             # the stretch over which a hole grows or shrinks
TRACKS = [
    dict(line=[(513.0, 259.3), (668.0, 305.0), (830.3, 305.0)], first=28.0, count=6,
         shapes=[('top_a', 0), ('top_a', 1), ('top_a', 2), ('top_b', 0), ('top_b', 1), ('top_b', 2)]),
    dict(line=[(545.0, BOTTOM[1] + 2), (815.0, BOTTOM[1] + 2)], first=6.0, count=5,
         shapes=[('bottom', 0), ('bottom', 1), ('bottom', 2), ('bottom', 3), ('bottom', 4)]),
]
SLOPE_OF = dict(top_a=math.degrees(math.atan(TOP_A[2])), top_b=0.0, bottom=0.0)


def on_line(line, s):
    """(x, y, degrees) at distance s along a line of points; the turn at a corner is spread over a hole's length."""
    legs = []
    for a, b in zip(line, line[1:]):
        legs.append((a, b, math.hypot(b[0] - a[0], b[1] - a[1]), math.degrees(math.atan2(b[1] - a[1], b[0] - a[0]))))
    at, deg = 0.0, legs[0][3]
    for i, (a, b, n, ang) in enumerate(legs):
        if s <= at + n or i == len(legs) - 1:
            k = (s - at) / n
            x, y = a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k
            deg = ang
            if i > 0 and s - at < HOLE / 2:                         # just past a corner
                deg = legs[i - 1][3] + (ang - legs[i - 1][3]) * (0.5 + (s - at) / HOLE)
            if i < len(legs) - 1 and at + n - s < HOLE / 2:         # just before one
                deg = ang + (legs[i + 1][3] - ang) * (0.5 - (at + n - s) / HOLE)
            return x, y, deg
        at += n


def holes():
    """[(shape name, index, track, slot)] for every moving hole."""
    return [(name, i, tr, k) for tr in TRACKS for k, (name, i) in enumerate(tr['shapes'])]


def hole_now(hole, t):
    """(x, y, scale, degrees) of a moving hole at share t of the loop."""
    name, _, tr, k = hole
    length = tr['count'] * HOLE
    s = (tr['first'] + k * HOLE + PITCH * SLOTS * t) % length
    x, y, deg = on_line(tr['line'], s)
    edge = min(s, length - s) / RAMP
    size = 1.0 if edge >= 1 else edge * edge * (3 - 2 * edge)
    return (x, y, size, deg - SLOPE_OF[name])


def hole_keys(hole):
    """[(time, x, y, scale, scale, deg)] for one loop, straight lines between; the jump back to the start of the
    row happens at scale 0, as two keys an instant apart."""
    tr, k = hole[2], hole[3]
    length = tr['count'] * HOLE
    speed = PITCH * SLOTS
    ts = {0.0, 1.0}
    marks = [0.0, RAMP * 0.25, RAMP * 0.5, RAMP * 0.75, RAMP, length - RAMP, length - RAMP * 0.75, length - RAMP * 0.5,
             length - RAMP * 0.25, length - 0.01]
    at = 0.0
    for a, b in zip(tr['line'], tr['line'][1:]):                    # and round each corner
        at += math.hypot(b[0] - a[0], b[1] - a[1])
        marks += [at - HOLE / 2, at - HOLE / 4, at, at + HOLE / 4, at + HOLE / 2]
    for mark in marks:
        for lap in range(-1, int(speed / length) + 2):
            t = (mark + lap * length - tr['first'] - k * HOLE) / speed
            if 0 < t < 1:
                ts.add(t)
    out = []
    for t in sorted(ts):
        x, y, size, deg = hole_now(hole, t)
        out.append((t, x, y, size, size, deg))
    return out


def hole_d(hole, m=(1, 0, 0, 1, 0, 0)):
    return d(T[hole[0]][hole[1]]['d'], mul(m, (1 / UNIT, 0, 0, 1 / UNIT, 0, 0)))


def bands(m):
    """The ink the moving holes are cut in (a little bigger than the gap left for it in the still strip)."""
    return d(T['bands'], m)


def window(name, m):
    """Where the frames show ('flat'): the hole cut in the still strip, a little bigger, so the two inks overlap
    and no hairline shows between them. Its ends are his own curves (trace.py), not straight cuts."""
    return d(T['clip_' + name], m)


# ---- the motion ------------------------------------------------------------------------------------------------

class Model:
    """spin scales the sway and the tumble, pop the overshoot as a piece grows back; the loop length is the
    writer's business."""

    def __init__(self, spin=1.0, pop=0.06):
        self.spin, self.pop = spin, pop

    def piece_now(self, piece, t):
        """(x, y, scale x, scale y, degrees) of a piece at share t of the loop. At t = 0 every piece is whole
        and upright in its place, which is the still."""
        (hx, hy), leave, turns = piece[1], piece[2], piece[3]
        lean = math.sqrt(self.spin)
        deg = math.copysign(2.0 + 8.0 * abs(turns), turns) * lean * math.sin(4 * math.pi * t)
        y = hy + math.copysign(2.5, turns) * lean * math.sin(2 * math.pi * t)
        s = (t - leave) % 1.0
        if s < GO:                                     # off it goes: slow to leave, fast into the mouth, shrinking
            w = s / GO
            far = w ** 2.5
            size = (1 - w) ** 1.5
            return (hx + (MOUTH[0] - hx) * far, y + (MOUTH[1] - y) * far, size, size,
                    deg + 360.0 * turns * self.spin * 2.2 * w * w)
        if s < GO + GROW:                              # a new one grows in its place, lands a touch big, settles
            g = (s - GO) / GROW
            size = g * (1 + 2 * self.pop * math.sin(math.pi * g))
            return (hx, y, size, size, deg - math.copysign(50.0, turns) * (1 - g) ** 2)
        return (hx, y, 1.0, 1.0, deg)

    def keys(self, piece):
        """[(time 0..1, x, y, sx, sy, deg)] for one loop, straight lines between them. The jump from the mouth
        back to its place happens while it is nothing (scale 0), as two keys an instant apart."""
        leave = piece[2]
        gone = leave + GO
        ts = {i / 24.0 for i in range(25)}
        ts |= {leave + GO * i / 8.0 for i in range(8)}
        ts |= {gone + 1e-4 + (GROW - 1e-4) * i / 6.0 for i in range(7)}
        ts.add(gone - 1e-5)
        return [(t,) + self.piece_now(piece, t) for t in sorted(x for x in ts if 0 <= x <= 1)]


def piece_d(name, m=(1, 0, 0, 1, 0, 0)):
    """A piece about its own middle, in drawable units."""
    return d(T[name]['d'], mul(m, (1 / UNIT, 0, 0, 1 / UNIT, 0, 0)))


def units(x, y):
    return ((x - VIEW[0]) / UNIT, (y - VIEW[1]) / UNIT)


def size():
    return (VIEW[2] / UNIT, VIEW[3] / UNIT)


# ---- writer: the app's own data (RenderingFilmArt.java) --------------------------------------------------------

JAVA = '''package com.fadcam.ui.faditor.rendering;

/**
 * The Rendering animation's shapes and motion, traced from the owner's sketch of 12-22. GENERATED by
 * tasks/design/icons-sound-setup/build.py from film/film.py ({look}): change it there, not here.
 * {{@link RenderingFilmView}} draws it. Path data is in a {w} x {h} box; lanes are filled even-odd.
 */
final class RenderingFilmArt {{
    private RenderingFilmArt() {{}}

    static final float WIDTH = {w}f;
    static final float HEIGHT = {h}f;
    /** One loop, in milliseconds. It joins itself. */
    static final int LOOP_MS = {ms};
    /** How far the frames slide in one loop. */
    static final float TRAVEL = {travel}f;

    /** The still strip, drawn last. */
    static final String STRIP = "{strip}";
    /** The frames (even-odd) and the pieces sitting in them; both slide by TRAVEL behind LANE_WINDOW. */
    static final String LANE = "{lane}";
    static final String IN_FRAMES = "{minis}";
    static final String LANE_WINDOW = "{clip_flat}";
    /** The ink the sprocket holes are cut in, and the holes, each about its own middle. */
    static final String BANDS = "{bands}";
    static final String[] HOLES = {{
{holes}
    }};
    /** For each hole, as KEYS below. A hole is never clipped: it grows and shrinks at the ends of its row. */
    static final float[][] HOLE_KEYS = {{
{hole_keys}
    }};

    /** The loose pieces, each about its own middle. */
    static final String[] PIECES = {{
{pieces}
    }};
    /** For each piece: time (0..1 of the loop), x, y, scale x, scale y, degrees; straight lines between rows. */
    static final float[][] KEYS = {{
{keys}
    }};
    /** The whole picture at rest as one outline, for when it is not moving. */
    static final String STILL = "{still}";
}}
'''


def java_art(look):
    model, ms = LOOKS[look]
    m = out_m()
    w, h = size()
    pieces = ',\n'.join('        "%s"' % piece_d(p[0]) for p in PIECES)
    def table(all_keys):
        rows = []
        for keys in all_keys:
            vals = []
            for k in keys:
                ux, uy = units(k[1], k[2])
                vals.append('%.4ff, %sf, %sf, %.3ff, %.3ff, %.1ff' % (k[0], f(ux), f(uy), k[3], k[4], k[5]))
            rows.append('        {' + ',  '.join(vals) + '}')
        return ',\n'.join(rows)

    return JAVA.format(look=look, w=f(w), h=f(h), ms=ms, travel=f(PITCH * SLOTS / UNIT), strip=strip(m),
                       lane=''.join(lane_flat(m)), minis=minis(m), clip_flat=window('flat', m), bands=bands(m),
                       holes=',\n'.join('        "%s"' % hole_d(h) for h in holes()),
                       hole_keys=table(hole_keys(h) for h in holes()), pieces=pieces,
                       keys=table(model.keys(p) for p in PIECES), still=data(frame(model, 0.0)))


# ---- the picture at one moment, as one outline -----------------------------------------------------------------

def frame(model, t):
    """Everything at time t (0..1 of the loop) as one pathops.Path in drawable units, holes real.
    t = 0 is the still."""
    import pathops
    add = lambda a, b: pathops.op(a, b, pathops.PathOp.UNION)
    cut = lambda a, b: pathops.op(a, b, pathops.PathOp.DIFFERENCE)
    both = lambda a, b: pathops.op(a, b, pathops.PathOp.INTERSECTION)

    def lane(parts, extra, names):
        ink = shape(parts[0])
        holes = shape(parts[1])
        for h in parts[2:]:
            holes = add(holes, shape(h))
        ink = cut(ink, holes)
        if extra:
            ink = add(ink, shape(extra))
        return both(ink, shape(window(names, m)))

    m = out_m()
    travel = PITCH * SLOTS * t
    slide = mul(m, mat(move=(travel, 0)))
    out = shape(strip(m))
    out = add(out, lane(lane_flat(slide), minis(slide), 'flat'))
    row = shape(bands(m))
    for hole in holes():
        x, y, size, deg = hole_now(hole, t)
        if size > 0.02:
            ux, uy = units(x, y)
            row = cut(row, shape(hole_d(hole, mul(mat((size, size), 0, (ux, uy)), mat(deg=deg)))))
    out = add(out, row)
    for piece in PIECES:
        x, y, sx, sy, deg = model.piece_now(piece, t)
        if sx <= 0.001 or sy <= 0.001:
            continue
        ux, uy = units(x, y)
        out = add(out, shape(piece_d(piece[0], mul(mat((sx, sy), 0, (ux, uy)), mat(deg=deg)))))
    return out


def shape(data):
    """Path data as this file writes it (M, L, C, Z, absolute) -> pathops.Path."""
    import re
    import pathops
    p = pathops.Path()
    for cmd, body in re.findall(r'([MLCZ])([^MLCZ]*)', data):
        v = [float(n) for n in re.findall(r'-?\d+\.?\d*', body)]
        if cmd == 'M':
            p.moveTo(v[0], v[1])
            for i in range(2, len(v), 2):
                p.lineTo(v[i], v[i + 1])
        elif cmd == 'L':
            for i in range(0, len(v), 2):
                p.lineTo(v[i], v[i + 1])
        elif cmd == 'C':
            for i in range(0, len(v), 6):
                p.cubicTo(*v[i:i + 6])
        else:
            p.close()
    return p


def data(p):
    """pathops.Path -> path data."""
    import pathops
    V = pathops.PathVerb
    take = {V.MOVE: 1, V.LINE: 1, V.QUAD: 2, V.CONIC: 2, V.CUBIC: 3, V.CLOSE: 0}
    letter = {V.MOVE: 'M', V.LINE: 'L', V.QUAD: 'Q', V.CONIC: 'Q', V.CUBIC: 'C', V.CLOSE: 'Z'}
    pts, out, i = list(p.points), [], 0
    for v in p.verbs:
        n = take[v]
        out.append(letter[v] + ' '.join('%s %s' % (f(x), f(y)) for x, y in pts[i:i + n]))
        i += n
    return ''.join(out)


LOOKS = dict(calm=(Model(spin=1.0, pop=0.05), 6600), lively=(Model(spin=1.8, pop=0.12), 3800))
