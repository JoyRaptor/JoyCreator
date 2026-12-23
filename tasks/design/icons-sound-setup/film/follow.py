"""Twelve steps following one piece from its place, through the lip, to where it pops up in its frame.

    python follow.py star out.png        any piece name from film.PIECES; lively timing

Needs skia-python and Pillow.
"""
import sys

from PIL import Image, ImageDraw

import film
import render


def main():
    name, out = sys.argv[1], sys.argv[2]
    model = film.LOOKS['lively'][0]
    number = [p[0] for p in film.PIECES].index(name)
    piece = film.PIECES[number]
    born = [m[5] for m in film.mini_list() if m[0] == number and 0 < m[5] < 1][0]
    run = film.GO * (1 - film.SQUEEZE)
    leave = piece[2]
    times = [leave + run * i / 6.0 for i in range(7)]                               # out of its place, to the lip
    times += [leave + run + (film.GO - run) * i / 3.0 for i in (1, 2)]              # squashed through it
    times += [born + film.POP * i for i in (0.35, 0.7, 1.4)]                        # and up in the frame
    shots = []
    for i, t in enumerate(times):
        im = render.shot(film.frame(model, t % 1.0), 2.2)
        ImageDraw.Draw(im).text((6, 5), str(i + 1), fill=(34, 211, 238))
        shots.append(im)
    w, h = shots[0].size
    sheet = Image.new('RGB', (4 * w + 3 * 6, 3 * h + 2 * 6), (40, 40, 48))
    for i, im in enumerate(shots):
        sheet.paste(im, ((i % 4) * (w + 6), (i // 4) * (h + 6)))
    sheet.save(out)
    print('done', out)


if __name__ == '__main__':
    main()
