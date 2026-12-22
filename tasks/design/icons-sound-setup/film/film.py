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
# piece, where he drew it (nudged in from the edges we cropped), share of the loop done at rest, spin (turns),
# where it first appears. The last is found by spawn.py: spots where a new piece does not land on another.
PIECES = [('square', (404, 363), 0.95, 0.10, None), ('open_star', (316, 292), 0.783, -0.16, None),
          ('star', (324, 452), 0.617, 0.20, None), ('note', (203, 292), 0.45, -0.12, None),
          ('picture', (197, 512), 0.283, 0.14, None), ('bell', (297, 130), 0.117, -0.22, None)]
SPAWN = dict(square=(249, 180), open_star=(179, 110), star=(193, 362), note=(179, 306), picture=(193, 516), bell=(291, 124))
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
    out = [poly([(x0 - travel - 200, -250), (760, -250), (760, 420), (x0 - travel - 200, 420)], m)]   # it sinks as it slides
    for j in range(-3 * SLOTS - 3, 4):
        out.append(d(T['top_a'][j % 3]['d'], mul(m, mat(move=(x0 + HOLE * j, y0 + HOLE * j * slope)))))
    return out


def window(name, m):
    """Where a lane shows ('flat' or 'climb'): the hole cut in the still strip, a little bigger, so the two inks
    overlap and no hairline shows between them. Its ends are his own curves (trace.py), not straight cuts."""
    return d(T['clip_' + name], m)


# ---- the motion ------------------------------------------------------------------------------------------------

class Model:
    """spin scales the tumble, pop the overshoot as a piece arrives; the loop length is the writer's business."""

    def __init__(self, spin=1.0, pop=0.06):
        self.spin, self.pop = spin, pop

    @staticmethod
    def along(u):
        """How far along its run a piece is (0 where it appears, 1 in the mouth): an easy drift, then the
        mouth takes it."""
        if u <= LIP:
            return 0.80 * (u / LIP) ** 1.5
        return 0.80 + 0.20 * ((u - LIP) / (1 - LIP)) ** 1.3

    def run(self, piece):
        """(start, bulge) of a piece's run: a gentle arc from where it appears to the mouth, bent just enough
        to pass through the place he drew it at the moment of rest (its share u0 of the loop)."""
        name, home, u0 = piece[0], piece[1], piece[2]
        p = self.along(u0)
        s = SPAWN.get(name) or piece[4]
        if s is None:                                           # no spot chosen: straight in along its own ray
            s = ((home[0] - p * MOUTH[0]) / (1 - p), (home[1] - p * MOUTH[1]) / (1 - p))
        k = 4 * p * (1 - p)
        bulge = ((home[0] - s[0] - (MOUTH[0] - s[0]) * p) / k, (home[1] - s[1] - (MOUTH[1] - s[1]) * p) / k)
        return s, bulge

    def at(self, piece, u):
        """(x, y, scale x, scale y, degrees) of a piece at share u of its own run. It grows from nothing where
        it appears, inside the picture, so the picture's edge never cuts it."""
        u0, turns = piece[2], piece[3]
        (sx0, sy0), (bx, by) = self.run(piece)
        p = self.along(u)
        k = 4 * p * (1 - p)
        x, y = sx0 + (MOUTH[0] - sx0) * p + bx * k, sy0 + (MOUTH[1] - sy0) * p + by * k
        if u < 0.10:                                   # grows from nothing, lands a touch big, settles
            grow = u / 0.10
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
               % (uid, window('flat', m), uid, window('climb', m)))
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
                .format(c=window('flat', m), ink=ink, a=''.join(lane_flat(m)), b=minis(m)))
    body.append('            <group>\n                <clip-path android:pathData="{c}" />\n'
                '                <group android:name="climb">\n'
                '                    <path {ink} android:fillType="evenOdd" android:pathData="{a}" />\n'
                '                </group>\n            </group>'.format(c=window('climb', m), ink=ink, a=''.join(lane_climb(m))))
    body.append('            <path %s android:pathData="%s" />' % (ink, strip(m)))
    targets.append(AVD_TARGET.format(name='film', ms=loop_ms, holders=holder('translateX', [(0, 0), (1, travel)])))
    targets.append(AVD_TARGET.format(name='climb', ms=loop_ms, holders='\n'.join(
        [holder('translateX', [(0, 0), (1, travel)]), holder('translateY', [(0, 0), (1, travel * TOP_A[2])])])))
    return AVD_HEAD.format(note=note, wdp=width_dp, hdp=round(width_dp * h / w), w=f(w), h=f(h),
                           body='\n'.join(body), targets='\n'.join(targets))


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
    /** How far the film slides in one loop, and how much the climbing holes sink for each unit they slide. */
    static final float TRAVEL = {travel}f;
    static final float CLIMB = {climb}f;

    /** The still strip, drawn last. */
    static final String STRIP = "{strip}";
    /** Frames and the flat rows of holes (even-odd), and the pieces sitting in the frames; both slide by TRAVEL. */
    static final String LANE = "{lane}";
    static final String IN_FRAMES = "{minis}";
    static final String LANE_WINDOW = "{clip_flat}";
    /** The holes that climb the flare (even-odd); slides by TRAVEL and sinks by TRAVEL * CLIMB. */
    static final String CLIMB_LANE = "{climb_lane}";
    static final String CLIMB_WINDOW = "{clip_climb}";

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
    rows = []
    for p in PIECES:
        vals = []
        for k in model.keys(p):
            ux, uy = units(k[1], k[2])
            vals.append('%.4ff, %sf, %sf, %.3ff, %.3ff, %.1ff' % (k[0], f(ux), f(uy), k[3], k[4], k[5]))
        rows.append('        {' + ',  '.join(vals) + '}')
    return JAVA.format(look=look, w=f(w), h=f(h), ms=ms, travel=f(PITCH * SLOTS / UNIT), climb=TOP_A[2], strip=strip(m),
                       lane=''.join(lane_flat(m)), minis=minis(m), clip_flat=window('flat', m),
                       climb_lane=''.join(lane_climb(m)), clip_climb=window('climb', m), pieces=pieces,
                       keys=',\n'.join(rows), still=data(frame(model, 0.0)))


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
    out = add(out, lane(lane_climb(mul(m, mat(move=(travel, travel * TOP_A[2])))), None, 'climb'))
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
