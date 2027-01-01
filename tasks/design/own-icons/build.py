"""OWN-ICONS: write the drawings in own.py into the app's drawables, under the old names.

    python -B build.py <names.txt>      (needs skia-pathops and svgelements, as icons-build/icons_to_android.py does)

Each file keeps the box of the picture it replaces (width, height, viewport, mirroring, tint, colour), so nothing on
a page moves. Pictures that were PNG become vectors of the same size and the PNG goes. Status-bar icons: plain white.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, '..', '..', '..')
RES = os.path.join(ROOT, 'app', 'src', 'main', 'res', 'drawable')
KIT = os.path.join(ROOT, 'studiokit', 'src', 'main', 'res', 'drawable')
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(HERE, '..', 'icons-build'))
import pathops  # noqa: E402
import icons_to_android as house  # noqa: E402
import own  # noqa: E402

PLAIN = {'ic_stat_notification', 'ic_notification_icon', 'ic_export_video', 'ic_broadcast_on_personal_24'}
PNG = {'ic_lightbulb': (128, '#FFD600'), 'play_button_rounded': (128, '#FFFFFF'), 'stop_rounded': (128, '#FFFFFF'),
       'ic_custom_location': (71, '#FFFFFF')}
NOTE = '<!-- Drawn anew for Joy Creator, in the hand of the rooms\' icons (tasks/design/own-icons/own.py, built by build.py beside it). -->'


def data(name):
    if name in own.OURS:
        return re.search(r'pathData="([^"]+)"', open(os.path.join(KIT, own.OURS[name] + '.xml'), encoding='utf-8').read()).group(1)
    fr = pathops.Path()
    fr.moveTo(0, 0); fr.lineTo(24, 0); fr.lineTo(24, 24); fr.lineTo(0, 24); fr.close()
    return house.path_data(pathops.op(house.flatten('<svg viewBox="0 0 24 24">%s</svg>' % (own.KIT.get(name) or own.ICONS[name])), fr, pathops.PathOp.INTERSECTION))


def scaled(d, k):
    if k == 1:
        return d
    assert not re.search(r'[a-zA]', d), 'only absolute moves, lines and curves are scaled'
    return re.sub(r'-?\d*\.?\d+', lambda m: ('%.2f' % (float(m.group()) * k)).rstrip('0').rstrip('.'), d)


def main():
    for n in open(sys.argv[1]).read().split():
        out = os.path.join(RES, n + '.xml')
        nl = '\n'
        if n in PNG:
            px, col = PNG[n]
            a = dict(width='%ddp' % px, height='%ddp' % px, viewportWidth='24', viewportHeight='24')
            png = os.path.join(RES, n + '.png')
            if os.path.exists(png):
                os.remove(png)
        else:
            raw = open(out, 'rb').read().decode('utf-8')
            nl = '\r\n' if '\r\n' in raw else '\n'
            a = dict(re.findall(r'android:(width|height|viewportWidth|viewportHeight|tint|autoMirrored)="([^"]+)"', raw.split('<path')[0]))
            col = re.search(r'android:fillColor="([^"]+)"', raw).group(1)
            if n in PLAIN:
                a.pop('tint', None)
                col = '@android:color/white'
        k = float(a['viewportWidth']) / 24
        x = ['<?xml version="1.0" encoding="utf-8"?>', NOTE, '<vector xmlns:android="http://schemas.android.com/apk/res/android"']
        keys = [q for q in ('width', 'height', 'viewportWidth', 'viewportHeight', 'tint', 'autoMirrored') if q in a]
        x += ['    android:%s="%s"%s' % (q, a[q], '>' if q == keys[-1] else '') for q in keys]
        x += ['    <path', '        android:fillColor="%s"' % col, '        android:pathData="%s" />' % scaled(data(n), k), '</vector>', '']
        open(out, 'w', encoding='utf-8', newline='').write(nl.join(x))

    for n in own.KIT:                                # same box and colour: only the drawing changes
        out = os.path.join(KIT, n + '.xml')
        raw = open(out, 'rb').read().decode('utf-8')
        assert len(re.findall('pathData="', raw)) == 1
        open(out, 'w', encoding='utf-8', newline='').write(re.sub(r'pathData="[^"]+"', 'pathData="%s"' % data(n), raw))


if __name__ == '__main__':
    main()
