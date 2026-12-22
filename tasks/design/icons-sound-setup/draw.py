"""ICON-b + VOX-3f: the drawings. Every icon is built from the few marks below, on a 24-unit grid.

One colour plus holes (the ICON-1 rule): ink is `currentColor`, a hole is black. `build.py` flattens each drawing
into ONE filled path with real holes, so it reads as a shape (zinc on black) and as a hole (cut out of solid cyan).
Bold: no stroke under 1.6 units, solids wherever a solid will do. The brush marks are smooth and loaded: a round,
full start that runs dry to a point.
"""
import math

INK, CUT = 'currentColor', '#000'


def f(v):
    s = ('%.2f' % v).rstrip('0').rstrip('.')
    return '0' if s in ('-0', '') else s


def P(d, cut=False, soft=0.6):
    """A solid. `soft` rounds its corners a little (a round-joined outline of the same paint)."""
    c = CUT if cut else INK
    st = ' stroke="%s" stroke-width="%s" stroke-linejoin="round"' % (c, f(soft)) if soft else ''
    return '<path d="%s" fill="%s"%s/>' % (d, c, st)


def S(d, w=2.2, cut=False, cap='round'):
    return ('<path d="%s" fill="none" stroke="%s" stroke-width="%s" stroke-linecap="%s" stroke-linejoin="round"/>'
            % (d, CUT if cut else INK, f(w), cap))


def C(cx, cy, r, cut=False):
    return '<circle cx="%s" cy="%s" r="%s" fill="%s"/>' % (f(cx), f(cy), f(r), CUT if cut else INK)


def R(x, y, w, h, r=0.0, cut=False):
    return '<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="%s"/>' % (
        f(x), f(y), f(w), f(h), f(r), CUT if cut else INK)


def G(body, tf):
    return '<g transform="%s">%s</g>' % (tf, body)


def pol(cx, cy, r, deg):
    a = math.radians(deg)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def arc(cx, cy, r, a0, a1):
    """Path data of a circular arc, angles in degrees, clockwise on screen when a1 > a0."""
    x0, y0 = pol(cx, cy, r, a0)
    x1, y1 = pol(cx, cy, r, a1)
    return 'M%s %sA%s %s 0 %d %d %s %s' % (f(x0), f(y0), f(r), f(r), abs(a1 - a0) > 180, a1 > a0, f(x1), f(y1))


def arc_pts(cx, cy, r, a0, a1, n=9):
    return [pol(cx, cy, r, a0 + (a1 - a0) * i / (n - 1)) for i in range(n)]


# ---------- the sound bar ----------

def bar(x, h, w=2.8, cy=12.0, cut=False):
    return R(x, cy - h / 2, w, h, w / 2, cut)


def bars_x(n, w=2.8, gap=1.6, cx=12.0):
    x0 = cx - (n * w + (n - 1) * gap) / 2
    return [x0 + i * (w + gap) for i in range(n)]


def bars(hs, w=2.8, gap=1.6, cx=12.0, cy=12.0):
    return ''.join(bar(x, h, w, cy) for x, h in zip(bars_x(len(hs), w, gap, cx), hs) if h)


def dot_col(x, h, w=2.8, cy=12.0):
    """A bar broken into grains: the same sound, fuzzy."""
    n = max(2, round(h / 4.0))
    step = (h - w) / (n - 1) if n > 1 else 0
    return ''.join(C(x + w / 2, cy - h / 2 + w / 2 + i * step, w / 2 * 0.86) for i in range(n))


# ---------- the sparkle ----------

def sparkle(cx, cy, r, cut=False, a=0.2):
    k = r * a
    d = 'M%s %sQ%s %s %s %sQ%s %s %s %sQ%s %s %s %sQ%s %s %s %sZ' % tuple(f(v) for v in (
        cx, cy - r, cx + k, cy - k, cx + r, cy, cx + k, cy + k, cx, cy + r, cx - k, cy + k, cx - r, cy,
        cx - k, cy - k, cx, cy - r))
    return P(d, cut, soft=0.5)


# ---------- the loaded brush mark ----------

def catmull(pts, n=20):
    q = [pts[0]] + list(pts) + [pts[-1]]
    out = []
    for i in range(1, len(q) - 2):
        p0, p1, p2, p3 = q[i - 1], q[i], q[i + 1], q[i + 2]
        for k in range(n):
            t = k / n
            out.append(tuple(0.5 * ((2 * p1[j]) + (-p0[j] + p2[j]) * t + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * t * t
                                    + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * t ** 3) for j in (0, 1)))
    out.append(tuple(pts[-1]))
    return out


def swash(pts, W, kind='loaded', tail=0.5, cut=False, shape=None, smooth=True):
    """A brush mark along `pts`, W units wide at its fullest.

    loaded: a round full start, running dry to a point over the last `tail` of its length.
    grow:   the same, the other way round (thin tail, full head).
    both:   thin, full, thin (a fade in and out).
    even:   full all along, round at both ends.
    `shape(t)` multiplies the width along the way (0..1).
    """
    c = catmull(pts) if smooth else list(pts)
    if not smooth:  # straight runs: sample them so the ends can be shaped
        d = []
        for a, b in zip(c, c[1:]):
            m = max(1, int(math.dist(a, b) / 0.45))
            for k in range(m):
                d.append((a[0] + (b[0] - a[0]) * k / m, a[1] + (b[1] - a[1]) * k / m))
        d.append(c[-1])
        c = d
    seg = [math.dist(a, b) for a, b in zip(c, c[1:])]
    total = sum(seg) or 1.0
    ts, run = [0.0], 0.0
    for s in seg:
        run += s
        ts.append(run / total)
    # more samples near the ends, where the outline turns fastest
    cap = min(0.45, (W / 2) / total)

    def round_end(u):
        return math.sqrt(max(0.0, 1 - (1 - u) ** 2))

    def prof(t):
        if kind == 'both':
            v = max(0.0, math.sin(math.pi * t)) ** 0.62
        elif kind == 'even':
            v = round_end(t / cap) if t < cap else round_end((1 - t) / cap) if t > 1 - cap else 1.0
        else:
            u = 1 - t if kind == 'grow' else t
            v = round_end(u / cap) if u < cap else 1.0
            if u > 1 - tail:
                v *= max(0.0, (1 - u) / tail) ** 0.72
        return v * (shape(t) if shape else 1.0)

    left, right = [], []
    n = len(c)
    for i, (p, t) in enumerate(zip(c, ts)):
        a, b = c[max(0, i - 1)], c[min(n - 1, i + 1)]
        dx, dy = b[0] - a[0], b[1] - a[1]
        L = math.hypot(dx, dy) or 1.0
        nx, ny = -dy / L, dx / L
        h = W / 2 * prof(t)
        left.append((p[0] + nx * h, p[1] + ny * h))
        right.append((p[0] - nx * h, p[1] - ny * h))
    ring = left + right[::-1]
    d = 'M' + 'L'.join('%s %s' % (f(x), f(y)) for x, y in ring) + 'Z'
    return '<path d="%s" fill="%s"/>' % (d, CUT if cut else INK)


def halo(mark_fn, grow, *a, **k):
    """A mark with a clear gap round it: cut a wider copy first, then ink it."""
    return mark_fn(*a, cut=True, **dict(k, **grow)) + mark_fn(*a, **k)


# ---------- things ----------

def bubble(x, y, w, h, r, cut=False, tail=True, flip=False):
    d = 'M%s %sH%sA%s %s 0 0 1 %s %sV%sA%s %s 0 0 1 %s %sH%sA%s %s 0 0 1 %s %sV%sA%s %s 0 0 1 %s %sZ' % tuple(f(v) for v in (
        x + r, y, x + w - r, r, r, x + w, y + r, y + h - r, r, r, x + w - r, y + h, x + r, r, r, x, y + h - r, y + r,
        r, r, x + r, y))
    out = P(d, cut, soft=0)
    if tail:
        a, b, c = (0.56, 0.86, 0.9) if flip else (0.44, 0.14, 0.1)
        out += P('M%s %sL%s %sL%s %sZ' % tuple(f(v) for v in (
            x + w * a, y + h - 0.4, x + w * c, y + h + h * 0.36, x + w * b, y + h - r * 0.9)), cut, soft=0.5)
    return out


def gear(cx, cy, ro, ri, hole, teeth=8):
    pts = []
    for i in range(teeth):
        a = 360.0 / teeth * i
        w_o, w_i = 360.0 / teeth * 0.2, 360.0 / teeth * 0.31
        pts += [pol(cx, cy, ri, a - w_i), pol(cx, cy, ro, a - w_o), pol(cx, cy, ro, a + w_o), pol(cx, cy, ri, a + w_i)]
    d = 'M' + 'L'.join('%s %s' % (f(x), f(y)) for x, y in pts) + 'Z'
    return P(d, soft=1.0) + C(cx, cy, ri - 0.2) + C(cx, cy, hole, cut=True)


BIN_BODY = 'M5.7 8.9H18.3L17.3 19.9A1.7 1.7 0 0 1 15.6 21.5H8.4A1.7 1.7 0 0 1 6.7 19.9Z'


def bin_top():
    return S('M3.8 6.3H20.2', 2.3) + S('M9.3 5.9V4.5A1 1 0 0 1 10.3 3.5H13.7A1 1 0 0 1 14.7 4.5V5.9', 1.9)


def brackets(a=2.9, b=21.1, arm=4.3, w=2.2):
    d = 'M%s %sV%sH%sM%s %sH%sV%sM%s %sV%sH%sM%s %sH%sV%s' % tuple(f(v) for v in (
        a, a + arm, a, a + arm,
        b - arm, a, b, a + arm,
        b, b - arm, b, b - arm,
        a + arm, b, a, b - arm))
    return S(d, w)


def bust(cx, top, r_head, r_body, cut=False):
    """Head and shoulders."""
    cy = top + r_head
    by = cy + r_head + 0.9 + r_body
    return C(cx, cy, r_head, cut) + P('M%s %sA%s %s 0 0 1 %s %sZ' % tuple(f(v) for v in (
        cx - r_body, by, r_body, r_body, cx + r_body, by)), cut, soft=0.5)


def head(cx, cy, r, a, turn, size=3.2, cut=False, soft=0.6):
    """An arrow head on a circle of radius r at angle a, pointing along it (turn = +1 clockwise, -1 the other way)."""
    return tri([pol(cx, cy, r + size, a), pol(cx, cy, r - size, a), pol(cx, cy, r, a + turn * math.degrees(size * 1.25 / r))],
               cut, soft)


def tri(pts, cut=False, soft=0.7):
    return P('M' + 'L'.join('%s %s' % (f(x), f(y)) for x, y in pts) + 'Z', cut, soft)


# ======================================================================================================
# The drawings.  ICONS: id -> (name on the page, drawable stem, where it is used, [(letter, title, what it shows, svg)])
# ======================================================================================================

def gust(y, x1, r, up, x0=3.0, w=2.3):
    """A straight run of wind that curls at its end."""
    if up:
        return S('M%s %sH%sA%s %s 0 1 0 %s %s' % tuple(f(v) for v in (x0, y, x1, r, r, x1 - r, y - r)), w)
    return S('M%s %sH%sA%s %s 0 1 1 %s %s' % tuple(f(v) for v in (x0, y, x1, r, r, x1 - r, y + r)), w)


def mic(cx=12.0, top=2.6, w=7.6, h=11.4, stripes=True):
    out = R(cx - w / 2, top, w, h, w / 2)
    if stripes:
        out += S('M%s %sH%s' % (f(cx - w / 2 - 1), f(top + h * 0.42), f(cx + w / 2 + 1)), 1.15, cut=True, cap='butt')
        out += S('M%s %sH%s' % (f(cx - w / 2 - 1), f(top + h * 0.66), f(cx + w / 2 + 1)), 1.15, cut=True, cap='butt')
    yk = top + h - 3.2
    rk = w / 2 + 2.3
    out += S('M%s %sA%s %s 0 0 0 %s %s' % tuple(f(v) for v in (cx - rk, yk, rk, rk, cx + rk, yk)), 2.0)
    out += S('M%s %sV%s' % (f(cx), f(yk + rk), f(21.0)), 2.0)
    out += S('M%s 21.2H%s' % (f(cx - 3.4), f(cx + 3.4)), 2.0)
    return out


def sine_pts(x0, x1, cy, amp, cycles=1.0, n=40):
    return [(x0 + (x1 - x0) * i / n, cy - amp * math.sin(2 * math.pi * cycles * i / n)) for i in range(n + 1)]


def noise():
    a = (S('M20.3 3.4L12.6 11.1', 2.5)
         + P('M10.3 9.1L14.6 13.4L10.3 20.9L2.8 13.4Z', soft=1.0)
         + S('M10.6 12.2L6.3 16.5', 1.15, cut=True, cap='butt')
         + C(15.6, 19.6, 1.45) + C(19.8, 17.2, 1.15) + C(19.6, 21.0, 0.95))
    xs = bars_x(5, 2.7, 1.5)
    b = dot_col(xs[0], 9) + dot_col(xs[1], 15) + bar(xs[2], 19, 2.7) + bar(xs[3], 13, 2.7) + bar(xs[4], 8, 2.7)
    g = (3.7, 9.2, 14.8, 20.3)
    dots = ''.join(C(g[i], g[j], 1.3) for i, j in ((0, 0), (1, 0), (0, 1), (3, 3), (2, 3), (3, 2)))
    wipe = [(3.0, 20.6), (8, 15.6), (14.5, 9.4), (21.4, 2.6)]
    c = dots + swash(wipe, 5.8, tail=0.55)
    return [('A', 'Broom and dust', 'A broom sweeping the specks away', a),
            ('B', 'Grainy to solid', 'Sound bars: fuzzy grains on the left, clean bars on the right', b),
            ('C', 'One clean wipe', 'A brush wiping a clear streak through speckle', c)]


def wind():
    a = gust(9.0, 12.6, 2.8, True, 5.0, 2.4) + gust(13.4, 17.4, 2.9, False, 3.0, 2.4) + S('M5 17.8H10.6', 2.4)
    b = gust(8.6, 16.0, 2.6, True, 3.0, 2.3) + bars([5, 8.5, 10, 7.5, 4.5], 2.7, 1.5, 12, 16.8)
    c = (swash([(2.4, 9.4), (9, 8.5), (15, 8.9), (18.9, 7.2), (18.7, 3.9), (15.6, 3.4), (14.3, 5.6)], 3.5, tail=0.62)
         + swash([(2.4, 15.2), (10, 14.4), (16.6, 15.0), (20.8, 17.2), (19.9, 20.7), (16.6, 20.6), (15.9, 18.2)], 3.9, tail=0.62))
    return [('A', 'Three gusts', 'Wind: three gusts, two of them curling', a),
            ('B', 'Gust over the sound', 'A gust blowing across the sound bars', b),
            ('C', 'Brushed gusts', 'Two brushed gusts that curl and run dry', c)]


def room_echo():
    a = (P('M12 2.7L21.3 10.4V21.2H2.7V10.4Z', soft=1.0)
         + C(7.6, 15.6, 1.75, cut=True)
         + S(arc(7.6, 15.6, 4.6, -52, 52), 1.7, cut=True) + S(arc(7.6, 15.6, 8.0, -46, 46), 1.7, cut=True))
    b = (S('M5 3H19A2 2 0 0 1 21 5V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V5A2 2 0 0 1 5 3Z', 2.1)
         + bars([6, 11, 7], 2.7, 1.7))
    c = (swash([(20.2, 2.4), (20.6, 12), (20.0, 21.6)], 3.4, kind='even', smooth=True)
         + C(5.4, 12, 2.9)
         + swash(arc_pts(5.4, 12, 6.6, -50, 50), 2.6, kind='both')
         + swash(arc_pts(5.4, 12, 10.6, -38, 38), 2.2, kind='both'))
    return [('A', 'Sound inside a house', 'A house with sound waves bouncing inside it', a),
            ('B', 'Sound in a box', 'Sound bars shut in a square room', b),
            ('C', 'Off the wall', 'A sound and its ripples reaching a wall', c)]


def hum():
    a = (R(8.3, 2.6, 2.5, 6.6, 1.1) + R(13.2, 2.6, 2.5, 6.6, 1.1)
         + P('M5.9 8.3H18.1V12.3A6.1 6.1 0 0 1 5.9 12.3Z', soft=0.8)
         + S('M12 18.4V20.7', 2.5)
         + S('M13 9.9L10.7 13.3H13.3L11 16.6', 1.45, cut=True))
    xs = bars_x(5, 2.8, 1.5)
    b = (bar(xs[0], 5) + bar(xs[1], 5) + bar(xs[3], 5) + bar(xs[4], 5)
         + R(xs[2], 9.4, 2.8, 12.2, 1.4)
         + G(R(-1.4, -3.3, 2.8, 6.6, 1.4), 'translate(%s 5.3) rotate(38)' % f(xs[2] + 2.9)))
    ring = [(3.0 + 18.6 * i / 90, 12 - 7.6 * max(0.0, 1 - i / 62) ** 1.25 * math.cos(2 * math.pi * 1.75 * i / 62))
            for i in range(91)]
    c = swash(ring, 3.1, tail=0.3, smooth=False)
    return [('A', 'The plug', 'A mains plug with a spark in it: the hum the wall socket makes', a),
            ('B', 'Snip the spike', 'Quiet sound with one tall spike, its top snipped off and falling', b),
            ('C', 'Ringing, dying down', 'One brush stroke that shakes hard, then settles flat', c)]


def polish():
    a = G(mic(), 'translate(-2.8 0)') + sparkle(19.1, 5.4, 3.2)
    b = (bars([8.4, 12, 8.4], 2.7, 1.25, 9.4, 8.8)
         + S('M%s 10.8A6.3 6.3 0 0 0 %s 10.8' % (f(9.4 - 6.3), f(9.4 + 6.3)), 2.0)
         + S('M9.4 17.1V21M6 21.2H12.8', 2.0) + sparkle(19.1, 5.4, 3.2))
    c = (swash([(13.0, 11.4), (8.4, 15.6), (2.8, 21.4)], 4.6, tail=0.8)
         + C(15.6, 8.4, 6.6, cut=True) + C(15.6, 8.4, 5.3)
         + S('M10.6 6.6L20.2 11.4', 1.25, cut=True, cap='butt')
         + sparkle(5.6, 6.2, 3.3))
    return [('A', 'Studio mic, sparkle', 'A studio microphone on its stand, with a sparkle', a),
            ('B', 'A mic made of sound', 'Three sound bars shaped as a microphone, with a sparkle', b),
            ('C', 'Hand mic, brushed', 'A hand-held microphone whose handle is one brush stroke, with a sparkle', c)]


def do_all():
    a = S('M3.9 20.1L12.6 11.4', 2.7) + sparkle(16.6, 7.4, 5.2) + sparkle(6.2, 6.2, 2.5) + sparkle(19.6, 17.6, 2.4)
    b = (bars([8, 13, 10, 6.5], 2.8, 1.5, 9.4, 15)
         + sparkle(17.6, 6.4, 6.0, cut=True, a=0.3) + sparkle(17.6, 6.4, 4.5) + sparkle(5.2, 4.6, 2.2))
    c = (swash([(2.4, 18.6), (7.6, 15.2), (13.6, 18.4), (21.6, 13.4)], 4.4, tail=0.55)
         + sparkle(6.6, 6.8, 3.6) + sparkle(13.8, 5.2, 2.3) + sparkle(19.2, 8.2, 2.9))
    return [('A', 'Magic wand', 'A wand with one big sparkle and two small ones: one tap does everything', a),
            ('B', 'Sound with sparkles', 'Sound bars under a big sparkle', b),
            ('C', 'One stroke, three sparkles', 'A single brush stroke with three sparkles over it', c)]


def loud():
    a = (bars([8.6, 8.6, 8.6, 8.6], 2.8, 1.6)
         + tri([(8.4, 2.6), (15.6, 2.6), (12, 5.8)]) + tri([(8.4, 21.4), (15.6, 21.4), (12, 18.2)]))
    b = (R(5.4, 8.6, 4.4, 12.6, 1.6) + R(14.2, 14.6, 4.4, 6.6, 1.6)
         + tri([(5.2, 2.8), (10.0, 2.8), (7.6, 6.2)]) + tri([(14.0, 12.0), (18.8, 12.0), (16.4, 8.6)]))
    c = (swash([(2.6, 7.6), (21.4, 7.6)], 5.8, kind='even', smooth=False,
               shape=lambda t: 0.62 + 0.38 * math.cos(2 * math.pi * 2.5 * t + math.pi))
         + swash([(2.6, 16.6), (21.4, 16.6)], 3.7, kind='even', smooth=False))
    return [('A', 'Squeezed level', 'Four sound bars the same height, squeezed from above and below', a),
            ('B', 'Loud down, quiet up', 'The tall bar is pushed down and the short bar pushed up', b),
            ('C', 'Lumpy, then level', 'A lumpy brush stroke above, the same stroke evened out below', c)]


def speed():
    a = (P('M2.6 15.6A9.4 9.4 0 0 1 21.4 15.6V17.5A1.2 1.2 0 0 1 20.2 18.7H3.8A1.2 1.2 0 0 1 2.6 17.5Z', soft=0.4)
         + S('M12 15.4L16.9 9.3', 1.9, cut=True) + C(12, 15.4, 2.0, cut=True))
    b = (S('M2.9 8.2H6.9M2.9 12H5.3M2.9 15.8H6.9', 1.9)
         + G(bars([9, 13.5, 18], 3.0, 1.5, 15.6, 12), 'translate(14.6 12) skewX(-14) translate(-15.6 -12)'))
    c = (swash([(3.4, 4.8), (10.6, 12), (3.4, 19.2)], 3.7, kind='even', smooth=False)
         + swash([(12.6, 4.8), (19.8, 12), (12.6, 19.2)], 3.7, kind='even', smooth=False))
    return [('A', 'Speed dial', 'A dial with its needle past the middle', a),
            ('B', 'Racing bars', 'Sound bars leaning forward, with speed lines behind', b),
            ('C', 'Brushed fast-forward', 'Two brushed arrow heads, one behind the other', c)]


def fade():
    a = tri([(3.0, 10.4), (21.0, 3.6), (21.0, 10.4)], soft=1.2) + tri([(3.0, 13.6), (3.0, 20.4), (21.0, 13.6)], soft=1.2)
    b = bars([3.2, 9, 15.5, 15.5, 9, 3.2], 2.35, 1.25)
    c = swash([(2.2, 13.6), (8, 11.6), (16, 12.4), (21.8, 10.4)], 8.4, kind='both')
    return [('A', 'Wedge up, wedge down', 'Two volume wedges: one growing, one shrinking', a),
            ('B', 'Bars rise and fall', 'Sound bars growing from nothing and shrinking back', b),
            ('C', 'A stroke that fades', 'One brush stroke: thin, full, thin again', c)]


def eq():
    def knob(x, y):
        return R(x - 3.7, y - 3.1, 7.4, 6.2, 2.2, cut=True) + R(x - 2.8, y - 2.2, 5.6, 4.4, 1.5)
    a = (S('M5.4 3.2V20.8M12 3.2V20.8M18.6 3.2V20.8', 2.0)
         + knob(5.4, 8.4) + knob(12, 15.4) + knob(18.6, 6.6))
    curve = 'M2.6 14.2C5.6 14.2 6 7 9.4 7S13.4 15.4 16.4 15.4S19.4 9.8 21.4 9.8'
    b = (P(curve + 'V20.6H2.6Z', soft=0.8)
         + C(9.4, 7, 3.5, cut=True) + C(9.4, 7, 2.3) + C(16.4, 15.4, 3.5, cut=True) + C(16.4, 15.4, 2.3))
    wave = [(2.4, 15.4), (5.4, 11.4), (8.8, 7.6), (12.4, 11.6), (15.6, 15.6), (18.6, 12.0), (21.6, 8.2)]
    c = (swash(wave, 3.4, tail=0.3)
         + C(8.8, 7.6, 3.1, cut=True) + C(8.8, 7.6, 2.05) + C(15.6, 15.6, 3.1, cut=True) + C(15.6, 15.6, 2.05))
    return [('A', 'Three sliders', 'Three sliders set at different heights', a),
            ('B', 'Hill and dip', 'The sound as a hill and a dip, with two handles to drag', b),
            ('C', 'Brushed curve, two handles', 'A brushed curve with two handles on it', c)]


def tone():
    a = (S('M8.4 2.8V10.4A3.6 3.6 0 0 0 15.6 10.4V2.8', 2.7) + S('M12 14V19.6', 2.7) + C(12, 20.2, 1.9)
         + S('M4.5 3.6Q3.3 6.2 4.5 8.8', 1.7) + S('M19.5 3.6Q20.7 6.2 19.5 8.8', 1.7))
    b = S('M3.6 12C6.1 2.4 9.5 2.4 12 12S17.9 21.6 20.4 12', 2.9)
    c = swash(sine_pts(3.0, 21.6, 12, 6.6, n=10), 4.0, tail=0.5)
    return [('A', 'Tuning fork', 'A tuning fork, ringing', a),
            ('B', 'One pure wave', 'A single smooth wave', b),
            ('C', 'Brushed wave', 'The same wave as one brush stroke', c)]


def echo():
    a = (bubble(2.4, 2.6, 11.6, 8.2, 3.0)
         + bubble(10.4, 10.2, 9.0, 6.2, 2.4, cut=True, tail=False) + bubble(11.3, 11.1, 7.2, 4.4, 1.9)
         + bubble(16.6, 16.6, 5.8, 4.6, 1.8, cut=True, tail=False) + bubble(17.4, 17.4, 4.2, 2.8, 1.2))
    b = bars([18.6, 11.4, 6.4, 3.4], 3.3, 2.2)
    def dab(cx, cy, s):
        return swash([(cx - 1.2 * s, cy + 3.4 * s), (cx + 0.2 * s, cy), (cx + 1.5 * s, cy - 3.6 * s)], 5.4 * s, tail=0.75)
    c = dab(5.6, 12, 1.25) + dab(13.2, 12.4, 0.92) + dab(19.4, 12.8, 0.62)
    return [('A', 'Hello, hello, hello', 'A speech bubble repeated twice, smaller each time', a),
            ('B', 'Bars that die away', 'Four separate bars, each shorter than the one before', b),
            ('C', 'Three dabs', 'A brush dab repeated twice, smaller each time', c)]


def reverb():
    def arch(hw, top, cut=False, grow=0.0):
        return P('M%s 21.2V%sA%s %s 0 0 1 %s %sV21.2Z' % tuple(f(v) for v in (
            12 - hw, top + hw, hw, hw, 12 + hw, top + hw)), cut, soft=0.6 + grow)
    a = arch(9.0, 2.9) + arch(6.5, 6.4, cut=True) + arch(4.6, 9.2) + arch(2.3, 13.0, cut=True)
    hs = [18.6, 14.6, 11.4, 8.8, 6.6, 4.8, 3.4]
    b = bars(hs, 1.75, 1.05)
    ring = arc_pts(12, 12, 8.5, -70, 250, n=17)
    c = C(12, 12, 3.0) + swash(ring, 3.5, tail=0.6)
    return [('A', 'Arch inside arch', 'A deep hall: one arch inside another, going back', a),
            ('B', 'A long soft tail', 'Many close bars sliding smoothly down to nothing', b),
            ('C', 'A room round the sound', 'A dot of sound with a brushed ring round it', c)]


def bleep():
    a = (bubble(2.8, 2.8, 18.4, 13.4, 4.4)
         + bubble(4.9, 4.9, 14.2, 9.2, 2.6, cut=True, tail=False)
         + R(6.8, 7.5, 10.4, 4.0, 1.1))
    b = (bar(2.4, 8.5, 2.6) + bar(5.9, 14, 2.6) + R(9.6, 7.9, 8.4, 8.2, 1.3)
         + bar(19.0, 10.5, 2.6))
    c = (bubble(2.8, 2.8, 18.4, 13.4, 4.4)
         + bubble(4.9, 4.9, 14.2, 9.2, 2.6, cut=True, tail=False)
         + swash([(7.0, 9.8), (12, 9.2), (17.6, 9.6)], 4.6, tail=0.62))
    return [('A', 'Blacked out', 'A speech bubble with the word inside blacked out', a),
            ('B', 'Block in the sound', 'Sound bars with a solid block where the word was', b),
            ('C', 'Brushed out', 'A speech bubble with the word inside painted over in one brush stroke', c),
            ('D', 'Cartoon swearing', 'A crooked, jagged speech bubble with a lightning tail, shouting $#!', bleep_redraw('$')),
            ('E', 'Cartoon swearing, at sign', 'The same bubble shouting @#!', bleep_redraw('@'))]


def before_after():
    a = (C(12, 12, 8.8) + P('M12 5.3A6.7 6.7 0 0 0 12 18.7Z', cut=True, soft=0)
         + C(8.6, 9.6, 1.15) + C(9.6, 14.2, 1.15) + C(7.2, 12.4, 0.95)
         + S('M12 2.7V21.3', 1.9))
    b = (dot_col(2.6, 12, 2.7) + dot_col(6.4, 17, 2.7)
         + S('M12 2.7V21.3', 1.8)
         + bar(14.9, 17, 2.7) + bar(18.7, 12, 2.7))
    ear = (S('M4.6 9.6A5.6 5.6 0 0 1 15.8 9.6C15.8 12.4 14.2 13.3 13.3 14.6C12.4 15.9 12.5 17.3 11.4 18.5A3.2 3.2 0 0 1 6.0 17.2', 2.3)
           + S('M7.6 9.9A2.6 2.6 0 0 1 12.8 9.9C12.8 11.2 11.8 11.7 11.1 12.7', 1.9))
    c = (G(ear, 'translate(-0.6 1.2) scale(0.9)')
         + S('M16.4 8.4H21M18.8 6L21.2 8.4L18.8 10.8', 1.9)
         + S('M21.2 15.6H16.6M18.8 13.2L16.4 15.6L18.8 18', 1.9))
    return [('A', 'Half and half', 'A disc split down the middle: specks on one side, solid on the other', a),
            ('B', 'Rough | clean', 'Grainy sound on the left of a line, clean sound on the right', b),
            ('C', 'Ear, this way and that', 'An ear with two arrows: listen one way, then the other', c),
            ('D', 'A, ear, B', 'An ear with the letter A on one side and B on the other', before_after_redraw())]


def rendering():
    glass = 'M6.6 4.4H17.4V6.6C17.4 9.6 13.9 10.4 13.9 12S17.4 14.4 17.4 17.4V19.6H6.6V17.4C6.6 14.4 10.1 13.6 10.1 12S6.6 9.6 6.6 6.6Z'
    a = (S('M5.2 3.3H18.8M5.2 20.7H18.8', 2.3) + P(glass, soft=0.5)
         + P('M8.7 6.2H15.3C15.1 7.9 13.5 8.8 12 10.1C10.5 8.8 8.9 7.9 8.7 6.2Z', cut=True, soft=0.3))
    xs = bars_x(5, 2.9, 1.4)
    hs = [8, 13.5, 18, 12.5, 7]
    b = ''.join(bar(x, h, 2.9) for x, h in zip(xs, hs))
    b += ''.join(R(x + 0.85, 12 - h / 2 + 0.85, 1.2, h - 1.7, 0.6, cut=True) for x, h in zip(xs[3:], hs[3:]))
    c = swash(arc_pts(12, 12, 8.0, -150, 150, n=17), 5.2, kind='grow', tail=0.9)
    return [('A', 'Hourglass', 'An hourglass with the sand run through', a),
            ('B', 'Filling in', 'Sound bars filling in from the left: three done, two still hollow', b),
            ('C', 'Brushed spinner', 'A brush stroke chasing its tail round a circle', c),
            ('D', 'Pieces into film', 'A star, a note and a dot pressed into one strip of film', rendering_redraw())]


# ---------- ICON-b ----------

def setup():
    a = gear(12, 12, 9.9, 7.3, 3.3)
    def knob(x, y, r=3.3):
        return C(x, y, r + 1.25, cut=True) + C(x, y, r)
    b = S('M3.2 7.4H20.8M3.2 16.6H20.8', 2.4) + knob(15.6, 7.4) + knob(8.4, 16.6)
    c = (R(2.8, 3.2, 18.4, 8.6, 4.3) + C(16.9, 7.5, 2.5, cut=True)
         + S('M3.4 17.4H20.6', 2.3) + knob(8.6, 17.4, 3.0))
    return [('A', 'Cog', 'A chunky cog wheel', a),
            ('B', 'Two sliders', 'Two sliders set to different places', b),
            ('C', 'Switch and slider', 'A switch that is on, over a slider', c)]


def remote():
    a = (R(3.2, 3.4, 9.6, 17.2, 2.4) + C(8.0, 8.6, 2.3, cut=True)
         + S(arc(13.4, 12, 4.0, -50, 50), 2.1) + S(arc(13.4, 12, 7.8, -44, 44), 2.1))
    b = (R(2.6, 7.4, 18.8, 11.4, 2.4) + C(12, 13.1, 3.7, cut=True) + C(12, 13.1, 1.8)
         + S('M8.4 21.4H15.6', 2.2) + S(arc(12, 7.6, 4.6, -140, -40), 1.9))
    c = (G(R(-3.7, -8.2, 7.4, 16.4, 3.4) + C(0, -4.6, 1.75, cut=True) + C(0, 0.4, 1.05, cut=True) + C(0, 3.9, 1.05, cut=True),
           'translate(8.4 13.9) rotate(-24)')
         + S(arc(13.2, 9.6, 3.7, -78, 12), 2.0) + S(arc(13.2, 9.6, 7.2, -74, 8), 2.0))
    return [('A', 'Phone, sending', 'This phone, its camera eye showing, sending waves out', a),
            ('B', 'Camera on a screen', 'A screen showing a camera eye, with a signal arriving', b),
            ('C', 'Handheld remote', 'A remote control, sending waves out', c)]


def detect():
    a = brackets() + bust(12, 6.2, 2.9, 5.2)
    b = (brackets(2.9, 21.1, 3.6)
         + P('M4.9 12Q12 4.4 19.1 12Q12 19.6 4.9 12Z', soft=0.8) + C(12, 12, 3.0, cut=True) + C(12, 12, 1.45))
    c = (S(arc(10.4, 10.4, 7.0, 0, 359.9) + 'Z', 2.4) + S('M15.9 15.9L20.6 20.6', 3.1)
         + bust(10.4, 6.3, 2.0, 3.3))
    return [('A', 'Person in the frame', 'A person caught inside camera frame corners', a),
            ('B', 'The watching eye', 'An eye inside camera frame corners', b),
            ('C', 'Person under the glass', 'A magnifying glass that has found a person', c)]


def space():
    a = (P('M11 13V4.3A8.7 8.7 0 1 0 19.7 13Z', soft=0.7)
         + P('M13.6 10.4V2.6A7.8 7.8 0 0 1 21.4 10.4Z', soft=0.7))
    b = (S('M3.5 4.6V19.4A1.2 1.2 0 0 0 4.7 20.6H19.3A1.2 1.2 0 0 0 20.5 19.4V4.6', 2.2)
         + R(6.4, 13.2, 5.0, 5.0, 1.0) + R(12.6, 13.2, 5.0, 5.0, 1.0) + R(6.4, 7.0, 5.0, 5.0, 1.0))
    c = (S('M8.6 2.7H15.4A2.4 2.4 0 0 1 17.8 5.1V18.9A2.4 2.4 0 0 1 15.4 21.3H8.6A2.4 2.4 0 0 1 6.2 18.9V5.1A2.4 2.4 0 0 1 8.6 2.7Z', 2.2)
         + P('M8.9 11.2Q10.4 9.9 12 11.2T15.1 11.2V17.9A0.7 0.7 0 0 1 14.4 18.6H9.6A0.7 0.7 0 0 1 8.9 17.9Z', soft=0.4))
    return [('A', 'Pie, one slice out', 'A pie chart with one slice pulled free: how the room is shared out', a),
            ('B', 'Box with room left', 'A box holding three blocks, with room for a fourth', b),
            ('C', 'Phone, part full', 'A phone filled partway up', c)]


def trash():
    back = S(arc(12.2, 15.1, 3.3, -150, 110), 1.7, cut=True) + head(12.2, 15.1, 3.3, -150, -1, 2.3, cut=True, soft=0.3)
    a = bin_top() + P(BIN_BODY, soft=0.5) + back
    b = (bin_top() + P(BIN_BODY, soft=0.5) + C(12, 15.0, 4.1, cut=True)
         + S('M12 12.9V15.1L13.7 16.3', 1.5))
    small = G(bin_top() + P(BIN_BODY, soft=0.5), 'translate(12 12.9) scale(0.6) translate(-12 -12.5)')
    c = small + S(arc(12, 12.4, 8.7, -118, 172), 2.2) + head(12, 12.4, 8.7, -118, -1, 3.3)
    return [('A', 'Bin with a way back', 'A bin with a turn-back arrow cut into it', a),
            ('B', 'Bin with a clock', 'A bin with a clock face cut into it: deleted, for now', b),
            ('C', 'Bin inside a turn-back arrow', 'A small bin ringed by a turn-back arrow', c)]



# ---------- the owner's three redraws (12-22, after his picks) ----------

BURST = [(2.6, 5.0), (6.2, 3.2), (8.4, 4.6), (12.4, 2.4), (14.6, 4.0), (19.0, 2.6), (21.8, 4.4),
         (20.6, 8.2), (22.2, 11.0), (20.4, 14.6), (16.6, 15.6), (14.0, 14.6), (10.6, 16.2),
         (8.8, 15.4), (8.0, 18.0), (9.8, 18.2), (5.2, 22.2), (6.6, 19.0), (4.8, 18.8), (5.6, 15.8),
         (2.2, 15.0), (3.4, 11.2), (1.8, 8.4)]


def swear(first):
    """Cartoon swearing, drawn as shapes: first sign, then # and !."""
    w = 1.3
    if first == '@':
        one = S(arc(6.9, 9.7, 2.55, 20, 330), w, cut=True) + C(6.9, 9.7, 0.95, cut=True) + S('M7.8 9.7H9.3', w, cut=True)
    else:
        one = (S('M8.7 7.9C8.7 6.3 5.3 6.2 5.3 8.1C5.3 9.9 8.7 9.5 8.7 11.4C8.7 13.1 5.2 13 5.2 11.5', w, cut=True)
               + S('M7 5.7V13.7', 1.1, cut=True))
    hash_ = S('M11.9 6.5L11.2 12.9M14.3 6.5L13.6 12.9M10.2 8.5H15.4M9.9 10.9H15.1', w, cut=True)
    bang = P('M17.3 6.1H19.3L18.8 10.7H17.8Z', cut=True, soft=0.3) + C(18.3, 12.5, 1.05, cut=True)
    return G(one + hash_ + bang, 'rotate(-5 12 9.6)')


def bleep_redraw(first='@'):
    return tri(BURST, soft=0.5) + swear(first)


EAR = ('M4.6 9.6A5.6 5.6 0 0 1 15.8 9.6C15.8 12.4 14.2 13.3 13.3 14.6C12.4 15.9 12.5 17.3 11.4 18.5A3.2 3.2 0 0 1 6.0 17.2',
       'M7.6 9.9A2.6 2.6 0 0 1 12.8 9.9C12.8 11.2 11.8 11.7 11.1 12.7')


def before_after_redraw():
    ear = G(S(EAR[0], 2.9) + S(EAR[1], 2.4), 'translate(7 6.07) scale(0.52)')
    a = S('M2.4 16.6L4.7 7.4L7 16.6M3.4 13.5H6', 1.6)
    b = S('M17.6 7.4V16.6M17.6 7.4H19A2.1 2.1 0 0 1 19 11.6H17.6M19 11.6A2.5 2.5 0 0 1 19 16.6H17.6', 1.6)
    return a + ear + b


# Rendering: loose pieces on the left, a press, one strip of film out of the right. The same parts make the still
# and the moving one (build.py), so they cannot drift apart.
FILM_X0, FILM_X1, FILM_Y0, FILM_Y1, FILM_STEP = 12.1, 22.5, 6.0, 18.0, 5.2
GATE = (9.9, 3.6, 2.3, 16.8, 1.15)
PIECES = [  # name, centre, body
    ('star', (4.1, 6.3), sparkle(4.1, 6.3, 2.7)),
    ('dot', (7.3, 10.7), C(7.3, 10.7, 1.4)),
    ('note', (4.4, 16.4), G(R(-1.8, -1.35, 3.6, 2.7, 1.35), 'translate(3.5 18.3) rotate(-20)')
     + S('M4.75 17.9V13.1', 1.4, cap='butt') + S('M4.75 13.4L6.9 14.9', 1.7)),
]


def film(x0, x1):
    """A strip of film from x0 to x1: frames with a row of sprocket holes above and below."""
    out = R(x0, FILM_Y0, x1 - x0, FILM_Y1 - FILM_Y0, 0)

    def hole(x, y, w, h, r):
        a, b = max(x, x0), min(x + w, x1)
        return R(a, y, b - a, h, r, cut=True) if b - a > 0.2 else ''
    x = FILM_X0 + 0.75
    while x > x0:
        x -= FILM_STEP
    while x < x1:
        out += hole(x, 9.5, 3.7, 5.0, 0.7)
        for hx in (x + 0.3, x + 0.3 + FILM_STEP / 2):
            out += hole(hx, 7.15, 1.35, 1.25, 0.35) + hole(hx, 15.6, 1.35, 1.25, 0.35)
        x += FILM_STEP
    return out


def gate():
    return R(*GATE)


def rendering_redraw():
    return ''.join(body for _, _, body in PIECES) + film(FILM_X0, FILM_X1) + gate()


ICONS = [
    # (id, group, name, drawable stem, where it is used, options)
    ('setup', 'nav', 'Setup', 'ic_nav_setup', 'Lobby floor word; opens all settings', setup()),
    ('remote', 'nav', 'Remote', 'ic_nav_remote', 'Lobby floor word; watch and control this phone\'s camera from a browser on your Wi-Fi', remote()),
    ('detect', 'nav', 'Detect', 'ic_nav_detect', 'Lobby floor word; people and things the camera found in your recordings', detect()),
    ('space', 'nav', 'Space', 'ic_nav_space', 'Settings row; what takes room on your phone', space()),
    ('trash', 'nav', 'Recently deleted', 'ic_nav_recently_deleted', 'Settings row and Library; deleted things you can still put back', trash()),
    ('noise', 'fx', 'Remove background noise', 'ic_fx_noise', 'Clean-up card', noise()),
    ('wind', 'fx', 'Windy outside', 'ic_fx_wind', 'Clean-up card', wind()),
    ('room_echo', 'fx', 'Remove room echo', 'ic_fx_room_echo', 'Clean-up card', room_echo()),
    ('hum', 'fx', 'Cut hum and ring', 'ic_fx_hum', 'Clean-up card', hum()),
    ('mic', 'fx', 'Good-mic polish', 'ic_fx_mic_polish', 'Clean-up card', polish()),
    ('all', 'fx', 'Do it all', 'ic_fx_do_it_all', 'Clean-up card', do_all()),
    ('loud', 'fx', 'Even out loudness', 'ic_fx_loudness', 'Clean-up card', loud()),
    ('eq', 'fx', 'EQ', 'ic_fx_eq', 'Effect card; turn the low, middle and high parts up or down', eq()),
    ('tone', 'fx', 'Tone or noise', 'ic_fx_tone', 'Effect card; makes its own note, buzz or hiss', tone()),
    ('echo', 'fx', 'Echo', 'ic_fx_echo', 'Effect card; repeats of the sound that fade away', echo()),
    ('reverb', 'fx', 'Reverb', 'ic_fx_reverb', 'Effect card; a room around the sound', reverb()),
    ('bleep', 'fx', 'Bleep', 'ic_fx_bleep', 'Covers one word with a tone', bleep()),
    ('speed', 'fx', 'Speed', 'ic_fx_speed', 'Effect card (its own tab today)', speed()),
    ('fade', 'fx', 'Fade in / out', 'ic_fx_fade', 'Effect card (its own tab today)', fade()),
    ('before_after', 'fx', 'Before / After', 'ic_fx_before_after', 'The preview\'s switch', before_after()),
    ('rendering', 'fx', 'Rendering', 'ic_fx_rendering', 'A card while its preview or clean-up is being made', rendering()),
]

# The artist's own recommendation for each icon, as shown to the owner on 12-22.
REC = dict(setup='A', remote='A', detect='A', space='A', trash='B',
           noise='A', wind='A', room_echo='C', hum='A', mic='A', all='A', loud='B',
           eq='A', tone='B', echo='A', reverb='A', bleep='A', speed='A', fade='B',
           before_after='C', rendering='C')

# The owner's picks (12-22). D is a redraw from his notes: Bleep (cartoon swearing in a jagged bubble), Before / After
# ("A (ear) B") and Rendering D (pieces pressed into film). Rendering E replaced D the same day: the small icon cut
# from the owner's own sketch (film/icon.py; build.py adds it, and film/film.py is the animation it belongs to).
PICKS = dict(setup='A', remote='A', detect='B', space='A', trash='B',
             noise='A', wind='A', room_echo='C', hum='A', mic='A', all='A', loud='A',
             eq='B', tone='A', echo='A', reverb='A', bleep='D', speed='A', fade='B',
             before_after='D', rendering='E')
