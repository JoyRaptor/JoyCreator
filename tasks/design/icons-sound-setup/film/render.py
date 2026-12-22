"""Pictures of the Rendering animation, drawn from the same model as the drawables (film.frame).

    python render.py <out folder>     strip of moments, the still on dark and cut out of cyan, two GIFs
                                      (slow: about three minutes; preview/ holds the last set)

Needs skia-python and pillow.
"""
import os
import re
import sys

import skia
from PIL import Image

import film

INK, GROUND, CYAN, ON_GO = 0xFFE4E4E7, 0xFF000000, 0xFF22D3EE, 0xFF050507


def to_skia(data):
    p = skia.Path()
    for cmd, body in re.findall(r'([MLCQZ])([^MLCQZ]*)', data):
        v = [float(n) for n in re.findall(r'-?\d+\.?\d*', body)]
        if cmd == 'M':
            p.moveTo(*v)
        elif cmd == 'L':
            p.lineTo(*v)
        elif cmd == 'Q':
            p.quadTo(*v)
        elif cmd == 'C':
            p.cubicTo(*v)
        else:
            p.close()
    return p


def shot(path, px_per_unit, ink=INK, ground=GROUND, pad=0):
    path = to_skia(film.data(path))
    w, h = film.size()
    W, H = int(w * px_per_unit) + 2 * pad, int(h * px_per_unit) + 2 * pad
    surface = skia.Surface(W, H)
    c = surface.getCanvas()
    c.clear(ground)
    c.translate(pad, pad)
    c.clipRect(skia.Rect.MakeWH(w * px_per_unit, h * px_per_unit))
    c.scale(px_per_unit, px_per_unit)
    c.drawPath(path, skia.Paint(AntiAlias=True, Color=ink))
    return Image.fromarray(surface.makeImageSnapshot().toarray(colorType=skia.kRGBA_8888_ColorType)).convert('RGB')


def main():
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    looks = film.LOOKS
    still = film.frame(looks['calm'][0], 0.0)
    shot(still, 4).save(os.path.join(out, 'still.png'))
    shot(still, 4, ON_GO, CYAN).save(os.path.join(out, 'still_cyan.png'))
    for name, (model, ms) in looks.items():
        n = 8
        row = [shot(film.frame(model, i / (n * 6.0)), 2) for i in range(n)]          # one frame's worth of the loop
        sheet = Image.new('RGB', (row[0].width * 4 + 12, row[0].height * 2 + 4), (40, 40, 48))
        for i, im in enumerate(row):
            sheet.paste(im, ((i % 4) * (im.width + 4), (i // 4) * (im.height + 4)))
        sheet.save(os.path.join(out, 'strip_%s.png' % name))
        fps = 20                                                    # what the app draws
        count = int(ms / 1000 * fps)
        frames = [shot(film.frame(model, i / count), 1.6).quantize(4, dither=Image.Dither.NONE) for i in range(count)]   # four greys: small file, clean edges
        frames[0].save(os.path.join(out, 'rendering_%s.gif' % name), save_all=True, append_images=frames[1:],
                       duration=int(1000 / fps), loop=0, optimize=True)
    print('done', out)


if __name__ == '__main__':
    main()
