"""The Rendering animation, built from the owner's sketch (traced.json, made by trace.py).

Loose pieces drift in from the left with a little spin, get sucked into the curling mouth of the film strip,
squash as they pass, and turn up inside the frames while the strip slides right. It loops without a jump.

One description of the motion (Model) feeds three writers, so they cannot drift apart:
  svg()      an animated SVG (SMIL), to look at in a browser
  avd()      an Android AnimatedVectorDrawable
  frame()    the picture at any moment as one outline (used for the still, and by render.py)

Everything is in the sketch's pixels until it is written out; VIEW says which part of the sketch shows.
How the parts move, cheaply: the strip is still; two groups slide behind it (frames + flat holes, and the
three holes that climb the flare); six pieces each carry three small groups. Nothing morphs.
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
LIP = 0.95                     # the part of a piece's loop spent drifting; the rest is the gulp
# piece, where he drew it (nudged in from the edges we cropped), share of the loop done at rest, spin (turns)
PIECES = [('square', (404, 363), 0.95, 0.10), ('open_star', (316, 292), 0.783, -0.16), ('star', (324, 452), 0.617, 0.20),
          ('note', (203, 292), 0.45, -0.12), ('picture', (197, 512), 0.283, 0.14), ('bell', (297, 130), 0.117, -0.22)]
# What each piece looks like once it is in a frame: shape, size, tilt, nudge from the frame's middle.
MINI = dict(square=('square', 0.55, -8, (0, 0)), open_star=('open_star', 0.56, 6, (0, 2)), star=('star', 0.62, 10, (0, 0)),
            note=('note', 0.62, 0, (0, 0)), picture=('picture', 0.5, -6, (0, 0)), bell=('drop', 1.0, 0, (-30, 2)))
STEPS = [0, .02, .04, .06, .08, .11, .15, .25, .35, .45, .55, .65, .75, .85, .9, .93, .95, .96, .97, .98, .99, 1.0]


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
    """Frames, the flat top holes and the bottom holes: [a sheet of ink, then every hole cut in it]. Joined
    and filled even-odd, that is the lane."""
    travel = PITCH * SLOTS
    out = [poly([(500 - travel - 200, 280), (900, 280), (900, 565), (500 - travel - 200, 565)], m)]
    for k in range(-SLOTS - 1, 2):
        i = k % 3
        out.append(d(T['frames'][i]['d'], mul(m, mat((1, FRAME_SQUASH[i]), 0, (SLOT0 + PITCH * k, FRAME_Y[i])))))
    for j in range(-3 * SLOTS - 4, 6):
        out.append(d(T['bottom'][j % 6]['d'], mul(m, mat(move=(BOTTOM[0] + HOLE * j, BOTTOM[1])))))
        out.append(d(T['top_b'][j % 6]['d'], mul(m, mat(move=(TOP_B[0] + HOLE * j, TOP_B[1])))))
    return out


def minis(m):
    """The pieces as they sit in the frames. Frame -j carries piece j, so each turns up after it goes in."""
    out = []
    for k in range(-SLOTS - 1, 2):
        name = PIECES[(-k - 1) % SLOTS][0]
        shape, size, tilt, (dx, dy) = MINI[name]
        out.append(d(T[shape]['d'], mul(m, mat((size, size), tilt, (SLOT0 + PITCH * k + dx, FRAME_Y[k % 3] + dy)))))
    return ''.join(out)


def lane_climb(m):
    """The three holes that climb the flare, the same way: [sheet, holes...]."""
    x0, y0, slope = TOP_A
    travel = PITCH * SLOTS
    out = [poly([(x0 - travel - 200, 150), (760, 150), (760, 420), (x0 - travel - 200, 420)], m)]
    for j in range(-3 * SLOTS - 3, 4):
        out.append(d(T['top_a'][j % 3]['d'], mul(m, mat(move=(x0 + HOLE * j, y0 + HOLE * j * slope)))))
    return out


def window(names, m, grow=2.5):
    """Where a lane shows. Grown a little past the hole cut in the still strip, so the two inks overlap and
    no hairline shows between them."""
    return ''.join(poly(grown(T['windows'][n], grow), m) for n in names)


def grown(pts, by):
    """A convex outline (clockwise on screen) pushed out by `by` on every side."""
    lines = []
    for i, a in enumerate(pts):
        b = pts[(i + 1) % len(pts)]
        dx, dy = b[0] - a[0], b[1] - a[1]
        n = math.hypot(dx, dy)
        nx, ny = dy / n, -dx / n                       # outward for a clockwise outline, y down
        lines.append((a[0] + nx * by, a[1] + ny * by, dx, dy))
    out = []
    for i, (x1, y1, dx1, dy1) in enumerate(lines):
        x0, y0, dx0, dy0 = lines[i - 1]
        det = dx0 * dy1 - dy0 * dx1
        k = ((x1 - x0) * dy1 - (y1 - y0) * dx1) / det
        out.append((x0 + dx0 * k, y0 + dy0 * k))
    return out


# ---- the motion ------------------------------------------------------------------------------------------------

class Model:
    """spin scales the tumble, pop the overshoot as a piece arrives; the loop length is the writer's business."""

    def __init__(self, spin=1.0, pop=0.06):
        self.spin, self.pop = spin, pop

    @staticmethod
    def along(u):
        """How far along its run (0 start, 1 in the mouth): an easy drift, then the mouth takes it."""
        if u <= LIP:
            return 0.80 * (u / LIP) ** 1.6
        return 0.80 + 0.20 * ((u - LIP) / (1 - LIP)) ** 1.3

    @staticmethod
    def entry(u):
        return 150.0 * max(0.0, 1 - u / 0.15) ** 2

    def start(self, piece):
        """Where a piece's run begins, so that at rest it sits where he drew it."""
        _, home, u0, _ = piece
        hx, hy = home[0] - MOUTH[0], home[1] - MOUTH[1]
        n = math.hypot(hx, hy)
        e = self.entry(u0)
        hx, hy = hx - e * hx / n, hy - e * hy / n
        p = self.along(u0)
        return (MOUTH[0] + hx / (1 - p), MOUTH[1] + hy / (1 - p))

    def at(self, piece, u):
        """(x, y, scale x, scale y, degrees) of a piece at share u of its own run."""
        _, home, u0, turns = piece
        sx0, sy0 = self.start(piece)
        p = self.along(u)
        x, y = sx0 + (MOUTH[0] - sx0) * p, sy0 + (MOUTH[1] - sy0) * p
        ox, oy = sx0 - MOUTH[0], sy0 - MOUTH[1]
        n = math.hypot(ox, oy)
        e = self.entry(u)
        x, y = x + e * ox / n, y + e * oy / n
        if u < 0.08:                                   # arrives small, lands a touch big, settles
            grow = u / 0.08
            sx = sy = grow * (1 + self.pop * math.sin(math.pi * grow) * 2)
        elif u < 0.88:
            sx = sy = 1.0
        elif u <= LIP:                                 # leans toward the mouth before it goes
            w = (u - 0.88) / (LIP - 0.88)
            sx, sy = 1 + 0.08 * w, 1 - 0.06 * w
        else:                                          # squashed thin as it passes, gone by the end
            w = (u - LIP) / (1 - LIP)
            sx, sy = 1.08 - 0.83 * w, 0.94 - 0.34 * w
            if w > 0.8:
                k = 1 - (w - 0.8) / 0.2
                sx, sy = sx * k, sy * k
        deg = 360.0 * turns * self.spin * (u - u0)
        if u > LIP:
            deg += math.copysign(110.0, turns) * ((u - LIP) / (1 - LIP)) ** 2
        return (x, y, sx, sy, deg)

    def keys(self, piece):
        """[(time 0..1, x, y, sx, sy, deg)] for one loop, starting from rest. The jump back to the start of its
        run happens while it is nothing (scale 0), as two keys an instant apart."""
        u0 = piece[2]
        us = sorted(set(STEPS + [u0]))
        after = [u for u in us if u >= u0]
        before = [u for u in us if u <= u0]
        out = []
        for u in after:
            out.append(((u - u0),) + self.at(piece, u))
        for u in before:
            t = (1 - u0) + u + (1e-4 if u == 0 else 0)
            out.append((min(t, 1.0),) + self.at(piece, u))
        return out

    def piece_now(self, piece, t):
        u = (piece[2] + t) % 1.0
        return self.at(piece, u)


def piece_d(name, m=(1, 0, 0, 1, 0, 0)):
    """A piece about its own middle, in drawable units."""
    return d(T[name]['d'], mul(m, (1 / UNIT, 0, 0, 1 / UNIT, 0, 0)))


def units(x, y):
    return ((x - VIEW[0]) / UNIT, (y - VIEW[1]) / UNIT)


def size():
    return (VIEW[2] / UNIT, VIEW[3] / UNIT)


# ---- writer: animated SVG --------------------------------------------------------------------------------------

def svg(model, loop_ms, uid='film', width=None):
    m = out_m()
    w, h = size()
    travel = PITCH * SLOTS / UNIT
    out = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 %s %s"%s fill="currentColor">'
           % (f(w), f(h), ' width="%s"' % width if width else '')]
    out.append('<clipPath id="%s-a"><path d="%s"/></clipPath><clipPath id="%s-b"><path d="%s"/></clipPath>'
               % (uid, window(['frames', 'bottom', 'top_b'], m), uid, window(['top_a'], m)))
    anim = '<animateTransform attributeName="transform" type="%s" values="%s" keyTimes="%s" dur="%dms" repeatCount="indefinite"/>'
    for piece in PIECES:
        keys = model.keys(piece)
        times = ';'.join('%.4f' % k[0] for k in keys)
        move = ';'.join('%s %s' % tuple(f(v) for v in units(k[1], k[2])) for k in keys)
        scale = ';'.join('%.3f %.3f' % (k[3], k[4]) for k in keys)
        turn = ';'.join('%.1f' % k[5] for k in keys)
        out.append('<g>' + anim % ('translate', move, times, loop_ms) + '<g>' + anim % ('scale', scale, times, loop_ms)
                   + '<g>' + anim % ('rotate', turn, times, loop_ms) + '<path d="%s"/></g></g></g>' % piece_d(piece[0]))
    slide = '<animateTransform attributeName="transform" type="translate" from="0 0" to="%s %s" dur="%dms" repeatCount="indefinite"/>'
    out.append('<g clip-path="url(#%s-a)"><g>' % uid + slide % (f(travel), '0', loop_ms)
               + '<path fill-rule="evenodd" d="%s"/><path d="%s"/></g></g>' % (''.join(lane_flat(m)), minis(m)))
    out.append('<g clip-path="url(#%s-b)"><g>' % uid + slide % (f(travel), f(travel * TOP_A[2]), loop_ms)
               + '<path fill-rule="evenodd" d="%s"/></g></g>' % ''.join(lane_climb(m)))
    out.append('<path d="%s"/></svg>' % strip(m))
    return ''.join(out)


# ---- writer: Android AnimatedVectorDrawable --------------------------------------------------------------------

AVD_HEAD = '''<?xml version="1.0" encoding="utf-8"?>
<!-- {note} -->
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt">
    <aapt:attr name="android:drawable">
        <vector android:width="{wdp}dp" android:height="{hdp}dp"
            android:viewportWidth="{w}" android:viewportHeight="{h}">
{body}
        </vector>
    </aapt:attr>
{targets}
</animated-vector>
'''
AVD_TARGET = '''    <target android:name="{name}">
        <aapt:attr name="android:animation">
            <objectAnimator android:duration="{ms}" android:repeatCount="infinite"
                android:interpolator="@android:interpolator/linear">
{holders}
            </objectAnimator>
        </aapt:attr>
    </target>'''


def holder(prop, pairs):
    rows = '\n'.join('                    <keyframe android:fraction="%.4f" android:value="%s" />' % (t, f(v)) for t, v in pairs)
    return ('                <propertyValuesHolder android:propertyName="%s" android:valueType="floatType">\n%s\n'
            '                </propertyValuesHolder>' % (prop, rows))


def avd(model, loop_ms, note, width_dp=220):
    m = out_m()
    w, h = size()
    travel = PITCH * SLOTS / UNIT
    ink = 'android:fillColor="#FFFFFFFF"'
    body, targets = [], []
    for piece in PIECES:
        n = piece[0]
        x, y, sx, sy, deg = model.at(piece, piece[2])
        ux, uy = units(x, y)
        body.append('            <group android:name="{n}_go" android:translateX="{x}" android:translateY="{y}">\n'
                    '                <group android:name="{n}_size" android:scaleX="{sx}" android:scaleY="{sy}">\n'
                    '                    <group android:name="{n}_turn" android:rotation="{deg}">\n'
                    '                        <path {ink} android:pathData="{d}" />\n'
                    '                    </group>\n                </group>\n            </group>'
                    .format(n=n, x=f(ux), y=f(uy), sx=f(sx), sy=f(sy), deg=f(deg), ink=ink, d=piece_d(n)))
        keys = model.keys(piece)
        go = [(k[0],) + units(k[1], k[2]) for k in keys]
        targets.append(AVD_TARGET.format(name=n + '_go', ms=loop_ms, holders='\n'.join(
            [holder('translateX', [(k[0], k[1]) for k in go]), holder('translateY', [(k[0], k[2]) for k in go])])))
        targets.append(AVD_TARGET.format(name=n + '_size', ms=loop_ms, holders='\n'.join(
            [holder('scaleX', [(k[0], k[3]) for k in keys]), holder('scaleY', [(k[0], k[4]) for k in keys])])))
        targets.append(AVD_TARGET.format(name=n + '_turn', ms=loop_ms, holders=holder('rotation', [(k[0], k[5]) for k in keys])))
    body.append('            <group>\n                <clip-path android:pathData="{c}" />\n'
                '                <group android:name="film">\n'
                '                    <path {ink} android:fillType="evenOdd" android:pathData="{a}" />\n'
                '                    <path {ink} android:pathData="{b}" />\n                </group>\n            </group>'
                .format(c=window(['frames', 'bottom', 'top_b'], m), ink=ink, a=''.join(lane_flat(m)), b=minis(m)))
    body.append('            <group>\n                <clip-path android:pathData="{c}" />\n'
                '                <group android:name="climb">\n'
                '                    <path {ink} android:fillType="evenOdd" android:pathData="{a}" />\n'
                '                </group>\n            </group>'.format(c=window(['top_a'], m), ink=ink, a=''.join(lane_climb(m))))
    body.append('            <path %s android:pathData="%s" />' % (ink, strip(m)))
    targets.append(AVD_TARGET.format(name='film', ms=loop_ms, holders=holder('translateX', [(0, 0), (1, travel)])))
    targets.append(AVD_TARGET.format(name='climb', ms=loop_ms, holders='\n'.join(
        [holder('translateX', [(0, 0), (1, travel)]), holder('translateY', [(0, 0), (1, travel * TOP_A[2])])])))
    return AVD_HEAD.format(note=note, wdp=width_dp, hdp=round(width_dp * h / w), w=f(w), h=f(h),
                           body='\n'.join(body), targets='\n'.join(targets))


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
    out = add(out, lane(lane_flat(slide), minis(slide), ['frames', 'bottom', 'top_b']))
    out = add(out, lane(lane_climb(mul(m, mat(move=(travel, travel * TOP_A[2])))), None, ['top_a']))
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
