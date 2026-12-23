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
MOUTH = (502.0, 390.0)         # inside the lip of the mouth, where a piece ends up as it goes in
GO = 0.145                     # the share of the loop a piece takes from its place into the mouth
SQUEEZE = 0.26                 # the last part of that: at the lip, stretched and squashed thin as it goes in
GROW = 0.07                    # the share the next one takes to grow back where he drew it
LIP_SIZE = 0.67                # how big a piece still is when it reaches the lip
GAP = 1.9                      # the knock-out line round a moving piece, drawable units (2 dp at 200 dp wide)
POP = 0.05                     # the share of the loop a piece takes to pop up inside its frame
# piece, where he drew it (nudged in from the edges we cropped), when in the loop it leaves, which way it
# tumbles, the point its path bends toward, where its middle is when its edge meets the lip, and how long after
# it has gone in the next one starts to grow there.
# One goes at a time. It tumbles out of its place, speeds up along a bend toward the mouth, is still two thirds
# of its size at the lip, is squashed thin through it and pops up in the frame that is coming out. While it
# moves it carries a thin gap of the ground round its edge, so it passes in front of whatever it crosses.
# The order keeps crossings few: the note goes through the open star's place while that is empty, the picture
# through the star's; the bell bends round the top. Only the square, which sits at the mouth, is brushed past.
PIECES = [('square', (404, 363), 0.005, 1, None, (453, 371), 0.0),
          ('open_star', (316, 292), 0.160, -1, (400, 262), (454, 350), 0.130),
          ('note', (203, 292), 0.315, 1, (345, 262), (448, 350), 0.0),
          ('star', (324, 452), 0.470, 1, (392, 474), (439, 420), 0.135),
          ('picture', (203, 510), 0.625, -1, (345, 505), (430, 420), 0.0),
          ('bell', (297, 130), 0.780, -1, (432, 165), (460, 348), 0.0)]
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


def mini_list():
    """The pieces as they sit in the frames: [(piece number, shape, size, tilt, (x, y) on the lane at rest, the time
    it pops up)]. Frame -j-1 carries piece j: it is the frame coming out as that piece goes in. A frame from the
    loop before is already full (time below 0); the one for the loop after is not there yet (time above 1)."""
    out = []
    for k in range(-SLOTS - 1, 2):
        j = (-k - 1) % SLOTS
        loops = (-k - 1 - j) // SLOTS
        shape_name, size, tilt, (dx, dy) = MINI[PIECES[j][0]]
        # not before the piece has gone in, and not before its frame is far enough out of the mouth to be seen
        born = max(PIECES[j][2] + GO + 0.01, j / float(SLOTS) + 0.115)
        if j == SLOTS - 1:
            born = min(born, 1.0 - POP - 0.002)        # the last is whole when the loop comes round
        out.append((j, shape_name, size, tilt, (SLOT0 + PITCH * k + dx, FRAME_Y[k % 3] + dy), born + loops))
    return out


def mini_size(born, t, pop):
    """0 before it pops up, a touch big as it lands, then 1."""
    g = (t - born) / POP
    if g <= 0:
        return 0.0
    if g >= 1:
        return 1.0
    return g * (1 + 2.5 * pop * math.sin(math.pi * g))


def mini_d(mini, m=(1, 0, 0, 1, 0, 0)):
    """A mini about its own middle, in drawable units."""
    return d(T[mini[1]]['d'], mul(m, mul(mat((mini[2] / UNIT, mini[2] / UNIT)), mat(deg=mini[3]))))


def mini_keys(mini, pop):
    born = mini[5]
    if born <= 0 or born >= 1:
        s = 1.0 if born <= 0 else 0.0
        return [(0.0, mini[4][0], mini[4][1], s, s, 0.0), (1.0, mini[4][0], mini[4][1], s, s, 0.0)]
    ts = [0.0] + [born + POP * i / 6.0 for i in range(7)] + [1.0]
    return [(t, mini[4][0], mini[4][1], mini_size(born, t, pop), mini_size(born, t, pop), 0.0) for t in ts]


def minis(m, t, pop):
    """The minis at time t, as path data under m (sketch pixels in)."""
    out = []
    for mini in mini_list():
        s = mini_size(mini[5], t, pop)
        if s > 0.01:
            out.append(d(T[mini[1]]['d'], mul(m, mat((mini[2] * s, mini[2] * s), mini[3], mini[4]))))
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
        """(x, y, scale x, scale y, degrees, gap) of a piece at share t of the loop. gap is the width of the
        knock-out line round it (0 while it rests). At t = 0 every piece is whole and upright in its place,
        which is the still."""
        (hx, hy), leave, way, bend, lip, wait = piece[1], piece[2], piece[3], piece[4], piece[5], piece[6]
        lean = math.sqrt(self.spin)
        sway = way * 3.0 * lean * math.sin(4 * math.pi * t)
        y = hy + way * 2.5 * lean * math.sin(2 * math.pi * t)
        s = (t - leave) % 1.0
        run = GO * (1 - SQUEEZE)
        if s < run:                                    # tumbles out of its place and speeds up toward the mouth
            w = s / run
            far = w ** 1.8
            bx, by = bend if bend else ((hx + lip[0]) / 2.0, (y + lip[1]) / 2.0)
            px = (1 - far) ** 2 * hx + 2 * far * (1 - far) * bx + far * far * lip[0]
            py = (1 - far) ** 2 * y + 2 * far * (1 - far) * by + far * far * lip[1]
            size = 1 - (1 - LIP_SIZE) * far ** 0.8
            turn = w * w * (3 - 2 * w) * 0.35 + w * 0.65          # starts at once, eases upright at the lip
            return (px, py, size, size, sway * (1 - w) + way * 360.0 * turn, GAP * min(1.0, w / 0.12))
        if s < GO:                                     # at the lip: stretched tall, squashed thin, and in
            v = (s - run) / (GO - run)
            px = lip[0] + (MOUTH[0] - lip[0]) * v ** 0.8
            py = lip[1] + (MOUTH[1] - lip[1]) * v
            sx = LIP_SIZE * (0.07 + 0.93 * (1 - v) ** 1.7)
            sy = LIP_SIZE * (1 + 0.32 * math.sin(math.pi * min(1.0, v / 0.55))) * (1 - 0.85 * max(0.0, (v - 0.45) / 0.55) ** 1.5)
            return (px, py, sx, sy, 0.0, GAP * max(0.0, min(1.0, (0.92 - v) / 0.42)))
        g = (s - GO - wait) / GROW
        if g < 0:                                      # gone; the place waits for the next
            return (hx, y, 0.0, 0.0, sway, 0.0)
        if g < 1:                                      # a new one grows in its place, lands a touch big, settles
            size = g * (1 + 2 * self.pop * math.sin(math.pi * g))
            return (hx, y, size, size, sway - way * 50.0 * (1 - g) ** 2, 0.0)
        return (hx, y, 1.0, 1.0, sway, 0.0)

    def moving(self, piece, t):
        return (t - piece[2]) % 1.0 < GO

    def keys(self, piece):
        """[(time 0..1, x, y, sx, sy, deg, gap)] for one loop, straight lines between them. The jump from the
        mouth back to its place happens while it is nothing (scale 0), as two keys an instant apart."""
        leave, wait = piece[2], piece[6]
        run = GO * (1 - SQUEEZE)
        gone = leave + GO
        ts = {i / 24.0 for i in range(25)}
        ts |= {leave + run * i / 14.0 for i in range(15)}
        ts |= {leave + run * 0.12 * i / 2.0 for i in range(3)}
        ts |= {leave + run + (GO - run) * i / 8.0 for i in range(8)}
        ts |= {gone - 1e-5, gone + 1e-5, gone + wait}
        ts |= {gone + wait + 1e-4 + (GROW - 1e-4) * i / 6.0 for i in range(7)}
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
    /** The frames (even-odd); they slide by TRAVEL behind LANE_WINDOW. */
    static final String LANE = "{lane}";
    /** The pieces as they sit in the frames, each about its own middle, and for each its keys as KEYS below (in
     *  the lane's own place, before it slides): one pops up in the frame coming out as its piece goes in. */
    static final String[] IN_FRAMES = {{
{minis}
    }};
    static final float[][] IN_FRAME_KEYS = {{
{mini_keys}
    }};
    static final String LANE_WINDOW = "{clip_flat}";
    /** The ink the sprocket holes are cut in, and the holes, each about its own middle. */
    static final String BANDS = "{bands}";
    static final String[] HOLES = {{
{holes}
    }};
    /** For each hole, as KEYS below (gap always 0). A hole is never clipped: it grows and shrinks at the ends of its row. */
    static final float[][] HOLE_KEYS = {{
{hole_keys}
    }};

    /** The loose pieces, each about its own middle. */
    static final String[] PIECES = {{
{pieces}
    }};
    /** For each piece: time (0..1 of the loop), x, y, scale x, scale y, degrees, gap; straight lines between rows.
     *  gap is the width of the knock-out line round a piece on the move: everything else is cut back that far
     *  from its edge, so it passes in front. 0 while it rests. */
    static final int KEY = 7;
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
                gap = k[6] if len(k) > 6 else 0.0
                vals.append('%.4ff, %sf, %sf, %.3ff, %.3ff, %.1ff, %.2ff' % (k[0], f(ux), f(uy), k[3], k[4], k[5], gap))
            rows.append('        {' + ',  '.join(vals) + '}')
        return ',\n'.join(rows)

    return JAVA.format(look=look, w=f(w), h=f(h), ms=ms, travel=f(PITCH * SLOTS / UNIT), strip=strip(m),
                       lane=''.join(lane_flat(m)), minis=',\n'.join('        "%s"' % mini_d(x) for x in mini_list()),
                       mini_keys=table(mini_keys(x, model.pop) for x in mini_list()), clip_flat=window('flat', m), bands=bands(m),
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
    out = add(out, lane(lane_flat(slide), minis(slide, t, model.pop), 'flat'))
    row = shape(bands(m))
    for hole in holes():
        x, y, size, deg = hole_now(hole, t)
        if size > 0.02:
            ux, uy = units(x, y)
            row = cut(row, shape(hole_d(hole, mul(mat((size, size), 0, (ux, uy)), mat(deg=deg)))))
    out = add(out, row)
    rest, moved = [], []
    for piece in PIECES:
        x, y, sx, sy, deg, gap = model.piece_now(piece, t)
        if sx <= 0.002 or sy <= 0.002:
            continue
        ux, uy = units(x, y)
        p = shape(piece_d(piece[0], mul(mat((sx, sy), 0, (ux, uy)), mat(deg=deg))))
        (moved if gap > 0.01 else rest).append((p, gap))
    for p, _ in rest:
        out = add(out, p)
    for p, gap in moved:                               # a piece on the move passes in front: the rest is cut back
        ring = shape(data(p))                          # from its edge by the knock-out line, then it is drawn whole
        ring.stroke(2 * gap, pathops.LineCap.ROUND_CAP, pathops.LineJoin.ROUND_JOIN, 4)
        ring.convertConicsToQuads(0.05)
        out = add(cut(out, ring), p)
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
