"""Trace the owner's Rendering sketch into vector parts.

    python trace.py <sketch.jpg>      -> traced.json beside this file

The sketch itself stays out of the repo; traced.json is what the builder reads. Every shape here is cut
from his drawing: nothing is redrawn. Coordinates are the sketch's own pixels (1097 x 727).

Needs numpy, scipy, pillow, potracer.
"""
import json
import os
import sys

import numpy as np
import potrace
from PIL import Image, ImageDraw
from scipy import ndimage as ni

CUT = (740, 880)           # columns taken out of the strip: one frame shorter, so it sits on an upright phone

# Holes of the strip that stay where he drew them (the curling mouth). Named by a point inside each.
MOUTH_HOLES = [(463, 214), (492, 249), (502, 304), (485, 473), (507, 524), (457, 526), (405, 530)]
# Holes that become the moving lanes, by a point inside each, left to right.
FRAMES = [(602, 394), (767, 412), (915, 410)]
TOP_A = [(539, 267), (592, 280), (644, 298)]                       # the three that climb the flare
TOP_B = [(712, 302), (768, 306), (820, 304), (876, 301), (919, 298), (952, 294)]
BOTTOM = [(551, 522), (617, 531), (668, 536), (716, 532), (772, 536), (834, 538)]
# Where the moving lanes show through the strip, in the shortened strip's pixels. The still strip is cut away
# here and the lanes (film.py) fill it back in, so at rest the picture is his drawing again. No ruler lines: the
# frames' window ends on the curve of his own first and last frame, and each row of holes shows through a
# round-ended slot, so a hole grows out of the ink and shrinks back into it.
BAND = (318, 497)                       # rows the frames run in
FRAME_ENDS = (600, 775)                 # left of this the window is his first frame, right of this his last
ROWS = dict(                            # round-ended slots: (x0, y0), (x1, y1), half height
    bottom=((566, 533), (792, 533), 17),
    top_b=((724, 305), (795, 305), 15),
    top_a=((550, 270.2), (640, 296.8), 14))   # the three that climb the flare; still ink is left between it and top_b
OVERLAP = 3                             # the lanes are shown this much past the cut, so no hairline opens
# Loose pieces: every ink blob whose box sits inside the given box (x0, y0, x1, y1).
PIECES = dict(bell=(255, 90, 340, 170), note=(135, 222, 262, 356), open_star=(270, 215, 362, 376),
              square=(350, 300, 455, 426), picture=(70, 390, 228, 565), star=(230, 408, 358, 532),
              drop=(538, 334, 594, 470))


def trace(mask, origin=(0.0, 0.0)):
    """A boolean mask (sketch pixels) -> list of closed curves, each a list of segments in sketch pixels."""
    curves = []
    for curve in potrace.Bitmap(~mask).trace(turdsize=4, alphamax=1.15, opttolerance=0.45):
        def pt(p):
            return [round(p.x - origin[0], 2), round(p.y - origin[1], 2)]
        segs = [['M', pt(curve.start_point)]]
        for s in curve.segments:
            if s.is_corner:
                segs.append(['L', pt(s.c)])
                segs.append(['L', pt(s.end_point)])
            else:
                segs.append(['C', pt(s.c1), pt(s.c2), pt(s.end_point)])
        curves.append(segs)
    return curves


def main():
    ink = np.array(Image.open(sys.argv[1]).convert('L')) < 128
    lab, _ = ni.label(ink)
    boxes = ni.find_objects(lab)
    strip_id = int(np.bincount(lab.ravel())[1:].argmax()) + 1
    strip = lab == strip_id
    holes, _ = ni.label(~strip)

    def hole(at):
        return holes == holes[at[1], at[0]]

    out = dict(size=list(ink.shape[::-1]), cut=list(CUT))

    # Lane holes, each about its own middle, plus where he put it.
    def lane(points):
        res = []
        for at in points:
            m = hole(at)
            cy, cx = ni.center_of_mass(m)
            res.append(dict(at=[round(cx, 1), round(cy, 1)], d=trace(m, (cx, cy))))
        return res
    out['frames'], out['top_a'], out['top_b'], out['bottom'] = lane(FRAMES), lane(TOP_A), lane(TOP_B), lane(BOTTOM)

    # The strip with only the mouth's holes left open, then one frame cut out of its length.
    solid = ni.binary_fill_holes(strip)
    whole = np.concatenate([solid[:, :CUT[0]], solid[:, CUT[1]:]], axis=1)
    out['solid'] = trace(whole)                                   # the strip with no holes at all (small icon)
    out['mouth'] = [dict(at=list(at), d=trace(hole(at))) for at in MOUTH_HOLES]
    for at in MOUTH_HOLES:
        solid &= ~hole(at)
    solid = np.concatenate([solid[:, :CUT[0]], solid[:, CUT[1]:]], axis=1)
    def short(m):
        return np.concatenate([m[:, :CUT[0]], m[:, CUT[1]:]], axis=1)

    def tall(m, by):
        """A mask stretched up and down about its own middle, so a frame's end curve spans the whole band."""
        ys = np.nonzero(m.any(axis=1))[0]
        mid = (ys.min() + ys.max()) / 2
        im = Image.fromarray(m.astype(np.uint8) * 255)
        return np.array(im.transform(im.size, Image.AFFINE, (1, 0, 0, 0, 1 / by, mid - mid / by), Image.BILINEAR)) > 127

    h, w = solid.shape
    xx = np.arange(w)[None, :]
    rows = np.arange(h)[:, None]
    first, last = tall(short(hole(FRAMES[0])), 1.1), tall(short(hole(FRAMES[2])), 1.25)
    frames = ((first & (xx < FRAME_ENDS[0])) | ((xx >= FRAME_ENDS[0]) & (xx <= FRAME_ENDS[1])) | (last & (xx > FRAME_ENDS[1])))
    frames = frames & (rows >= BAND[0]) & (rows <= BAND[1])

    def slot(a, b, r):
        im = Image.new('1', (w, h), 0)
        dr = ImageDraw.Draw(im)
        dr.line([a, b], fill=1, width=int(2 * r))
        for cx, cy in (a, b):                 # long pointed ends: a hole shows first as a dot on the centre line
            dr.ellipse([cx - 2.2 * r, cy - r, cx + 2.2 * r, cy + r], fill=1)
        return np.array(im, bool)

    flat = frames | slot(*ROWS['bottom']) | slot(*ROWS['top_b'])
    climb = slot(*ROWS['top_a'])
    cut = flat | climb
    print('window pixels outside the strip:', int((cut & ~solid).sum()))
    out['clip_flat'] = trace(ni.binary_dilation(flat, iterations=OVERLAP))
    out['clip_climb'] = trace(ni.binary_dilation(climb, iterations=OVERLAP))
    out['strip'] = trace(solid & ~cut)

    for name, (x0, y0, x1, y1) in PIECES.items():
        m = np.zeros_like(ink)
        for i, sl in enumerate(boxes, 1):
            if i != strip_id and sl[1].start >= x0 and sl[1].stop <= x1 and sl[0].start >= y0 and sl[0].stop <= y1:
                m |= lab == i
        ys, xs = np.nonzero(m)
        cx, cy = (xs.min() + xs.max()) / 2, (ys.min() + ys.max()) / 2
        out[name] = dict(at=[round(cx, 1), round(cy, 1)], box=[int(xs.max() - xs.min()), int(ys.max() - ys.min())],
                         d=trace(m, (cx, cy)))
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'traced.json')
    with open(path, 'w', newline='\n') as f:
        json.dump(out, f, separators=(',', ':'))
    print('wrote', path, os.path.getsize(path), 'bytes')
    for k in PIECES:
        print(k, out[k]['at'], out[k]['box'], len(out[k]['d']), 'curves')


if __name__ == '__main__':
    main()
