"""ICON-1: turn the owner's picked icons into Android vector drawables.

    python -I icons_to_android.py <UI-Icons-options.html> <picks.json> <res/drawable dir> <preview.html>

Needs skia-pathops and svgelements (pip, in a venv). Every drawing, whoever drew it, is flattened into ONE white
filled path on a 24-unit grid: strokes become outlines, dashes become dashes, masks and cut-outs become real holes
(Android vectors have no masks, no dashes and no "paint it the background colour"). So the icon reads the same on
any background, and the ON state (solid cyan, icon punched out) is the app tinting it the ground colour on cyan.

Each drawing is centred and scaled so its longer side is 20 units (the 2-unit margin of a 24 dp icon).
The preview page shows every result at 48 dp, at 24 dp in a 40 dp button, and chosen, beside its source.
"""
import json
import math
import re
import sys
import xml.etree.ElementTree as ET

import pathops
import svgelements as se

INK, CUT = 'ink', 'cut'
LIVE = 20.0  # longest side, in the 24-unit grid

# The options page's glyph styles (UI-Icons-options.html, "the glyph itself"), in rule order.
CSS = [
    ('ln', dict(fill='none', stroke='currentColor', sw=1.6, cap='round', join='round')),
    ('so', dict(fill='currentColor', stroke='none')),
    ('f', dict(fill='currentColor', stroke='none')),
    ('s', dict(fill='none', stroke='currentColor', sw=1.8, cap='round', join='round')),
    ('t', dict(sw=1.15)),
    ('r', dict(sw=1.4)),
    ('w', dict(sw=2.2)),
    ('d', dict(dash=[1.6, 2.2])),
    ('c', dict(fill='none', stroke='cut', sw=1.5, cap='round', join='round')),
    ('cw', dict(sw=1.9)),
    ('cf', dict(fill='cut', stroke='none')),
    ('co', dict(fill='cut', stroke='currentColor', sw=1.6, join='round')),
    ('gap', dict(fill='currentColor', stroke='cut', sw=1.6, join='round')),
    ('jbl', dict(sw=1.1)),
    ('jbe', dict(fill='none', stroke='cut', sw=0.8, cap='round')),
]
JB_HEAD = ("<ellipse class='f' cx='6' cy='5' rx='3.9' ry='4.5'/><rect class='f' x='1.2' y='3.6' width='1.3' height='2.8' rx='.65'/>"
           "<rect class='f' x='9.5' y='3.6' width='1.3' height='2.8' rx='.65'/><circle class='jbe' cx='4.4' cy='4.4' r='1.3'/>"
           "<circle class='jbe' cx='7.6' cy='4.4' r='1.3'/><path class='jbe' d='M5 6.9q1 .9 2 0'/>")
JB_BODY = ("<path class='jbl' d='M2.7 7.9 1.3 8.6M9.3 7.9l1.4.7M1.5 10.4A1.05 1.05 0 1 1 .55 8.65M10.5 10.4a1.05 1.05 0 1 0 .95-1.75"
           "M3.5 10.6q2.5 1.3 5 0M4.6 12.2q1.4.7 2.8 0'/><circle class='f' cx='6' cy='13.7' r='.55'/>")

CAP = {'butt': pathops.LineCap.BUTT_CAP, 'round': pathops.LineCap.ROUND_CAP, 'square': pathops.LineCap.SQUARE_CAP}
JOIN = {'miter': pathops.LineJoin.MITER_JOIN, 'round': pathops.LineJoin.ROUND_JOIN, 'bevel': pathops.LineJoin.BEVEL_JOIN}


# ---------- sources -> one SVG string each ----------

def page_data(html):
    icons = json.loads(re.search(r'<script type="application/json" id="icons">(.*?)</script>', html, re.S).group(1))
    codex = json.loads(re.search(r'<script type="application/json" id="codex">(.*?)</script>', html, re.S).group(1)
                       .replace('<\\/', '</'))
    rows = {it['id']: it for g in icons['groups'] for it in g['items']}
    opts = {o['key']: o for v in codex.values() for o in v}
    return rows, opts


def joybot(v):
    return re.sub(r'\{\{(jbh?) ([-\d.]+) ([-\d.]+) ([-\d.]+)\}\}',
                  lambda m: '<g transform="translate(%s %s) scale(%s)">%s%s</g>' % (
                      m.group(2), m.group(3), m.group(4), JB_HEAD, JB_BODY if m.group(1) == 'jb' else ''), v)


def px_rects(rows):
    out = []
    for y, r in enumerate(rows):
        x = 0
        while x < 16:
            if r[x] == '#':
                x0 = x
                while x < 16 and r[x] == '#':
                    x += 1
                out.append('<rect x="%d" y="%d" width="%d" height="1"/>' % (x0, y, x - x0))
            else:
                x += 1
    return ''.join(out)


def source_svg(spec, rows, opts):
    if 'claude' in spec:
        row, d = spec['claude']
        v = rows[row][d]
        if d == 'D':
            return '<svg viewBox="-1 -1 18 18" fill="currentColor">%s</svg>' % px_rects(v)
        return '<svg viewBox="0 0 24 24"><g class="%s">%s</g></svg>' % ('so' if d == 'B' else 'ln', joybot(v))
    if 'codex' in spec:
        o = opts[spec['codex']]
        return '<svg viewBox="%s" fill="currentColor">%s</svg>' % (o['vb'], o['body'])
    if 'path24' in spec:
        return '<svg viewBox="0 0 24 24" fill="currentColor"><path d="%s"/></svg>' % spec['path24']
    if 'svg' in spec:
        return spec['svg']
    return None


# ---------- an SVG -> one filled region ----------

def paint_of(v):
    if v is None or v == 'none':
        return None
    v = v.strip().lower()
    if v in ('currentcolor', 'white', '#fff', '#ffffff', 'ink'):
        return INK
    if v in ('black', '#000', '#000000', 'cut', 'var(--cut)'):
        return CUT
    raise ValueError('colour %r: icons are one colour plus holes' % v)


def num(v, d=0.0):
    return d if v is None else float(re.sub(r'[a-z%]+$', '', v.strip()))


def shape_d(tag, a):
    if tag == 'path':
        return a.get('d', '')
    if tag == 'rect':
        x, y, w, h = num(a.get('x')), num(a.get('y')), num(a.get('width')), num(a.get('height'))
        rx = a.get('rx', a.get('ry'))
        ry = a.get('ry', a.get('rx'))
        rx = min(num(rx), w / 2)
        ry = min(num(ry), h / 2)
        if rx <= 0 or ry <= 0:
            return 'M%g %gH%gV%gH%gZ' % (x, y, x + w, y + h, x)
        return ('M%g %gH%gA%g %g 0 0 1 %g %gV%gA%g %g 0 0 1 %g %gH%gA%g %g 0 0 1 %g %gV%gA%g %g 0 0 1 %g %gZ' % (
            x + rx, y, x + w - rx, rx, ry, x + w, y + ry, y + h - ry, rx, ry, x + w - rx, y + h, x + rx, rx, ry, x,
            y + h - ry, y + ry, rx, ry, x + rx, y))
    if tag in ('circle', 'ellipse'):
        cx, cy = num(a.get('cx')), num(a.get('cy'))
        rx = num(a.get('r')) if tag == 'circle' else num(a.get('rx'))
        ry = num(a.get('r')) if tag == 'circle' else num(a.get('ry'))
        return 'M%g %gA%g %g 0 1 0 %g %gA%g %g 0 1 0 %g %gZ' % (cx - rx, cy, rx, ry, cx + rx, cy, rx, ry, cx - rx, cy)
    if tag == 'line':
        return 'M%g %gL%g %g' % (num(a.get('x1')), num(a.get('y1')), num(a.get('x2')), num(a.get('y2')))
    if tag in ('polyline', 'polygon'):
        p = re.findall(r'[-\d.eE]+', a.get('points', ''))
        d = 'M' + ' '.join(p)
        return d + ('Z' if tag == 'polygon' else '')
    return None


def to_pathops(d, m, closed):
    """svgelements path in user space -> pathops path in device space."""
    p = pathops.Path()
    sp = se.Path(d) * m
    sp.reify()
    open_ = False
    for seg in sp:
        if isinstance(seg, se.Move):
            if open_ and closed:
                p.close()
            p.moveTo(seg.end.x, seg.end.y)
            open_ = True
        elif isinstance(seg, se.Close):
            p.close()
            open_ = False
        elif isinstance(seg, se.Line):
            p.lineTo(seg.end.x, seg.end.y)
        elif isinstance(seg, se.QuadraticBezier):
            p.quadTo(seg.control.x, seg.control.y, seg.end.x, seg.end.y)
        elif isinstance(seg, se.CubicBezier):
            p.cubicTo(seg.control1.x, seg.control1.y, seg.control2.x, seg.control2.y, seg.end.x, seg.end.y)
        elif isinstance(seg, se.Arc):
            for c in seg.as_cubic_curves():
                p.cubicTo(c.control1.x, c.control1.y, c.control2.x, c.control2.y, c.end.x, c.end.y)
    if open_ and closed:
        p.close()
    return p


def op(a, b, kind):
    if a is None:
        return b if kind == pathops.PathOp.UNION else None
    return pathops.op(a, b, kind)


def style_of(el, inh):
    st = dict(inh)
    a = el.attrib
    for k, n in (('fill', 'fill'), ('stroke', 'stroke'), ('fill-rule', 'rule'), ('stroke-linecap', 'cap'),
                 ('stroke-linejoin', 'join')):
        if k in a:
            st[n] = a[k]
    if 'stroke-width' in a:
        st['sw'] = num(a['stroke-width'])
    if 'stroke-dasharray' in a:
        st['dash'] = None if a['stroke-dasharray'] == 'none' else [float(x) for x in re.findall(r'[\d.]+', a['stroke-dasharray'])]
    cls = a.get('class', '').split()
    for name, rule in CSS:
        if name in cls:
            st.update(rule)
    for k in ('mask', 'clip-path', 'transform', 'class', 'style'):
        st.pop(k, None)
    return st


def accumulate(seq):
    """Paints in order -> (ink, holes): what ends up inked, and cut-outs nothing later covered."""
    ink = cut = None
    for kind, reg in seq:
        if kind == INK:
            ink = op(ink, reg, pathops.PathOp.UNION)
            if cut is not None:
                cut = pathops.op(cut, reg, pathops.PathOp.DIFFERENCE)
        else:
            cut = op(cut, reg, pathops.PathOp.UNION)
            if ink is not None:
                ink = pathops.op(ink, reg, pathops.PathOp.DIFFERENCE)
    return ink, cut


def paints(el, tag, m, st, defs):
    """(kind, region) for el itself (fill then stroke) or, for a group, its children in order."""
    if tag in ('g', 'svg'):
        for ch in el:
            yield from child_paints(ch, m, st, defs)
        return
    d = shape_d(tag, el.attrib)
    if not d:
        return
    fill, stroke = paint_of(st.get('fill', 'currentColor')), paint_of(st.get('stroke', 'none'))
    if fill:
        p = to_pathops(d, m, closed=True)
        p.fillType = pathops.FillType.EVEN_ODD if st.get('rule') == 'evenodd' else pathops.FillType.WINDING
        yield fill, pathops.simplify(p)
    if stroke and st.get('sw', 1.0) > 0:
        scale = math.sqrt(abs(m.a * m.d - m.b * m.c))
        p = to_pathops(d, m, closed=False)
        dash = st.get('dash')
        p.stroke(st.get('sw', 1.0) * scale, CAP[st.get('cap', 'butt')], JOIN[st.get('join', 'miter')], 4,
                 [x * scale for x in dash] if dash else None, 0)
        p.convertConicsToQuads()
        yield stroke, pathops.simplify(p)


def child_paints(ch, m, st, defs):
    tag = ch.tag.split('}')[-1]
    if tag in ('defs', 'mask', 'clipPath', 'title', 'desc'):
        return
    m2 = se.Matrix(ch.attrib['transform']) * m if 'transform' in ch.attrib else m
    st2 = style_of(ch, st)
    keep = None
    if 'mask' in ch.attrib:
        keep = render_children(defs[re.search(r'#([^)]+)', ch.attrib['mask']).group(1)], m2, ROOT_STYLE[0], defs)
    if 'clip-path' in ch.attrib:
        cp = render_children(defs[re.search(r'#([^)]+)', ch.attrib['clip-path']).group(1)], m2, ROOT_STYLE[0], defs, clip=True)
        keep = cp if keep is None else pathops.op(keep, cp, pathops.PathOp.INTERSECTION)
    if keep is None:
        yield from paints(ch, tag, m2, st2, defs)
        return
    # masked: flatten the child on its own, then keep only what the mask keeps (a hole inside stays a hole)
    ink, cut = accumulate(paints(ch, tag, m2, st2, defs))
    if cut is not None:
        yield CUT, pathops.op(cut, keep, pathops.PathOp.INTERSECTION)
    if ink is not None:
        yield INK, pathops.op(ink, keep, pathops.PathOp.INTERSECTION)


ROOT_STYLE = [None]


def render_children(el, m, st, defs, clip=False):
    """A mask's (or clip path's) region: white keeps, black removes."""
    acc = None
    st = dict(st, fill='currentColor' if clip else st.get('fill', 'currentColor'))
    for ch in el:
        for kind, reg in child_paints(ch, m, st, defs):
            if clip or kind == INK:
                acc = op(acc, reg, pathops.PathOp.UNION)
            elif acc is not None:
                acc = pathops.op(acc, reg, pathops.PathOp.DIFFERENCE)
    return acc


def flatten(svg):
    svg = re.sub(r"(\w[\w-]*)='([^']*)'", r'\1="\2"', svg)
    root = ET.fromstring(svg)
    vb = [float(x) for x in root.attrib['viewBox'].split()]
    defs = {e.attrib['id']: e for e in root.iter() if 'id' in e.attrib}
    st = dict(fill=root.attrib.get('fill', 'currentColor'), stroke='none', sw=1.0, cap='butt', join='miter', dash=None)
    ROOT_STYLE[0] = st
    return accumulate(paints(root, 'svg', se.Matrix(), st, defs))[0]


# ---------- region -> 24-unit path data ----------

def fit(p):
    x0, y0, x1, y1 = p.bounds
    s = LIVE / max(x1 - x0, y1 - y0)
    tx = 12 - (x0 + x1) / 2 * s
    ty = 12 - (y0 + y1) / 2 * s
    return p.transform(s, 0, 0, s, tx, ty)


def fmt(v):
    s = ('%.2f' % v).rstrip('0').rstrip('.')
    return '0' if s in ('-0', '') else s


def path_data(p):
    V = pathops.PathVerb
    take = {V.MOVE: 1, V.LINE: 1, V.QUAD: 2, V.CONIC: 2, V.CUBIC: 3, V.CLOSE: 0}
    letter = {V.MOVE: 'M', V.LINE: 'L', V.QUAD: 'Q', V.CONIC: 'Q', V.CUBIC: 'C', V.CLOSE: 'Z'}
    pts = list(p.points)
    out = []
    i = 0
    for v in p.verbs:
        n = take[v]
        out.append(letter[v] + ' '.join('%s,%s' % (fmt(x), fmt(y)) for x, y in pts[i:i + n]))
        i += n
    return ''.join(out)


VECTOR = '''<?xml version="1.0" encoding="utf-8"?>
<!-- ICON-1 (tasks/jobs/ICON-1_icons_rooms_tools_boards.md): {what}. White on a 24 dp grid; the app tints it
     (zinc when off; the ground colour on solid cyan when chosen). Generated by tasks/design/icons-build/icons_to_android.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="@android:color/white"
        android:pathData="{d}" />
</vector>
'''


def main():
    page, picks, outdir, preview = sys.argv[1:5]
    rows, opts = page_data(open(page, encoding='utf-8').read())
    spec = json.load(open(picks, encoding='utf-8'))
    cards = []
    for it in spec['icons']:
        svg = source_svg(it, rows, opts)
        if svg is None:
            print('%-24s reuses %s' % (it['name'], it['reuse']))
            continue
        if 'svg' in it:
            # a drawing made for the 24 grid (the Fable redraws): keep it where it was drawn, cut at the edge
            # (ic_make_paint's Joybot peeks in past the left and bottom on purpose)
            assert re.search(r'viewBox="0 0 24 24"', svg), it['name']
            frame = pathops.Path()
            frame.moveTo(0, 0); frame.lineTo(24, 0); frame.lineTo(24, 24); frame.lineTo(0, 24); frame.close()
            p = pathops.op(flatten(svg), frame, pathops.PathOp.INTERSECTION)
        else:
            p = fit(flatten(svg))
        d = path_data(p)
        what = it.get('from') or (('Claude %s %s' % tuple(it['claude'][::-1])) if 'claude' in it else
                                  ('Codex "%s"' % opts[it['codex']]['name']) if 'codex' in it else it['name'])
        what = what.replace('--', '-')
        with open('%s/%s.xml' % (outdir, it['name']), 'w', encoding='utf-8', newline='\n') as f:
            f.write(VECTOR.format(what=what, d=d))
        cards.append((it['name'], what, d, svg))
        print('%-24s %5d chars  %s' % (it['name'], len(d), what))
    write_preview(preview, cards)


def write_preview(path, cards):
    syms = []
    cell = []
    for name, what, d, svg in cards:
        syms.append('<symbol id="%s" viewBox="0 0 24 24"><path d="%s"/></symbol>' % (name, d))
        src = svg.replace('<svg ', '<svg width="48" height="48" color="#e4e4e7" ', 1)
        g = '<svg width="%d" height="%d" style="color:%s"><use href="#' + name + '" fill="currentColor"/></svg>'
        cell.append('<div class="c"><div class="n">%s</div><div class="w">%s</div><div class="r">'
                    '<span class="src">%s</span>%s<span class="btn">%s</span><span class="btn on">%s</span>'
                    '<span class="tiny">%s</span></div></div>' % (
                        name, what, src, g % (48, 48, '#e4e4e7'), g % (24, 24, '#a1a1aa'), g % (24, 24, '#000'),
                        g % (16, 16, '#a1a1aa')))
    html = ('<!doctype html><meta charset="utf-8"><title>ICON-1 drawables</title><style>body{background:#000;color:#e4e4e7;'
            'font:13px system-ui;margin:20px}.g{display:grid;grid-template-columns:repeat(auto-fill,minmax(300px,1fr));gap:10px}'
            '.c{background:#18181b;border-radius:12px;padding:10px}.n{font:600 12px monospace}.w{color:#71717a;font-size:11px;'
            'margin:2px 0 8px}.r{display:flex;gap:12px;align-items:center}.src{opacity:.55}.btn{width:40px;height:40px;'
            'border-radius:10px;background:#27272a;display:grid;place-items:center}.btn.on{background:#22d3ee}'
            '</style><svg width="0" height="0" style="position:absolute">' + ''.join(syms) + '</svg>'
            '<h1>ICON-1 drawables</h1><p>source (faded) &middot; the drawable at 48 dp &middot; 24 dp in a 40 dp button &middot;'
            ' chosen &middot; 16 dp</p><div class="g">' + ''.join(cell) + '</div>')
    open(path, 'w', encoding='utf-8').write(html)


if __name__ == '__main__':
    main()
