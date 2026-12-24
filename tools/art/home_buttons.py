"""Joy Creator's own pictures for the buttons on the home screen (FREE-1). Run from the repo root: python tools/art/home_buttons.py [sheet.png]
A bright gradient with a bold mark punched out of it, no words. Android 8 and up get the mark and the gradient apart, so the
phone gives them its own icon shape; older phones get one finished picture."""
import math, os, sys
from PIL import Image, ImageChops, ImageDraw

RES = 'app/src/main/res/'
INK = (10, 10, 14)
N, S = 432, 4                       # an adaptive icon's own size; drawn four times as large
AIR = 0.88                          # room around the mark, also inside a round icon


class Mark:
    """A drawing in units of 1/432, centre 0,0: ink 255 puts it on, 0 takes it off."""
    def __init__(self):
        self.m = Image.new('L', (N * S, N * S), 0)

    def _p(self, *v):
        return [(x * AIR + N / 2) * S for x in v]

    def rr(self, l, t, r, b, rad, ink=255):
        ImageDraw.Draw(self.m).rounded_rectangle(self._p(l, t, r, b), rad * S, fill=ink)
        return self

    def dot(self, x, y, r, ink=255):
        ImageDraw.Draw(self.m).ellipse(self._p(x - r, y - r, x + r, y + r), fill=ink)
        return self

    def poly(self, pts, rad=0, ink=255):
        """A polygon with round corners."""
        d = ImageDraw.Draw(self.m)
        q = [tuple(self._p(*p)) for p in pts]
        if len(q) > 2:
            d.polygon(q, fill=ink)
        if rad:
            d.line(q + q[:1], fill=ink, width=int(2 * rad * S))
            for x, y in q:
                d.ellipse([x - rad * S, y - rad * S, x + rad * S, y + rad * S], fill=ink)
        return self

    def arc(self, x, y, r, a, b, w, ink=255):
        d = ImageDraw.Draw(self.m)
        d.arc(self._p(x - r - w / 2, y - r - w / 2, x + r + w / 2, y + r + w / 2), a, b, fill=ink, width=int(w * S))
        for t in (a, b):
            self.dot(x + r * math.cos(math.radians(t)), y + r * math.sin(math.radians(t)), w / 2, ink)
        return self

    def person(self, x, y, k, ink=0):
        self.dot(x, y - 22 * k, 19 * k, ink)
        shoulders = Mark().dot(x, y + 40 * k, 37 * k)
        ImageDraw.Draw(shoulders.m).rectangle(shoulders._p(x - 60 * k, y + 34 * k, x + 60 * k, y + 90 * k), fill=0)
        self.m.paste(ink, mask=shoulders.m)
        return self


def film():
    return Mark().rr(-106, -70, 48, 70, 26).poly([(72, -8), (104, -38), (104, 38), (72, 8)], 9)


def camera():
    return Mark().rr(-46, -86, 46, -30, 20).rr(-104, -62, 104, 78, 28)


def back():
    return film().poly([(-78, 36), (-46, -8), (-28, 14), (-8, -14), (22, 36)], 5, 0).dot(6, -38, 10, 0)


def front():
    return film().person(-29, 0, 1.0)


def last():
    m = film().arc(-29, 2, 35, 20, 290, 14, 0)
    return m.poly([(-16, -52), (12, -32), (-18, -12)], 4, 0)


def both():
    m = Mark().rr(-106, -84, 22, 18, 22).poly([(42, -40), (66, -60), (66, -6), (42, -26)], 7)
    m.rr(-54, -36, 86, 96, 30, 0)
    return m.rr(-42, -24, 74, 84, 22).poly([(92, 22), (114, 2), (114, 58), (92, 38)], 7)


def stop():
    return Mark().dot(0, 0, 104).dot(0, 0, 78, 0).rr(-42, -42, 42, 42, 14)


def photo():
    return camera().dot(0, 8, 46, 0).dot(0, 8, 26).dot(74, -34, 9, 0)


def selfie():
    m = camera().dot(-34, -12, 11, 0).dot(34, -12, 11, 0)
    return m.arc(0, 8, 38, 25, 155, 14, 0)


def screen():
    m = Mark().rr(-66, -108, 66, 108, 26).rr(-14, -94, 14, -84, 5, 0)
    for x in (-1, 1):
        for y in (-1, 1):
            a, b = sorted((x * 40, x * 14))
            c, d = sorted((y * 52, y * 42))
            m.rr(a, c, b, d, 5, 0)
            a, b = sorted((x * 40, x * 30))
            c, d = sorted((y * 52, y * 24))
            m.rr(a, c, b, d, 5, 0)
    return m.dot(0, 0, 13, 0)


def light():
    m = Mark().poly([(-46, -24), (46, -24), (28, 10), (28, 98), (-28, 98), (-28, 10)], 10)
    m.rr(-70, -40, 70, -28, 0, 0).rr(-56, -52, 56, -38, 7).rr(-9, 26, 9, 60, 9, 0)
    for a in (-32, 0, 32):
        s, c = math.sin(math.radians(a)), -math.cos(math.radians(a))
        m.poly([(s * r * 1.15, -12 + c * r) for r in (66, 94)], 7)
    return m


SET = {  # name: mark, gradient from the top left to the bottom right (the rooms' own colours)
    'start_back_shortcut': (back, 0xFA3D5D, 0xFAA03D), 'start_front_shortcut': (front, 0xFF008C, 0xCC27FF),
    'start_current_shortcut': (last, 0x35F6BF, 0x97FE8B), 'start_dual_shortcut': (both, 0x38A3FF, 0x35F6BF),
    'stop_shortcut': (stop, 0xFF4B4B, 0xFF1F6B), 'fadshot_shortcut': (photo, 0x22D3EE, 0x38A3FF),
    'fadshot_front_shortcut': (selfie, 0xCC27FF, 0x7C5CFF), 'fadrec_screenshot_shortcut': (screen, 0x8B9DFF, 0x38D6FF),
    'flashlight_shortcut': (light, 0xFFD93D, 0xFAA03D)}


def rgb(h):
    return h >> 16, h >> 8 & 255, h & 255


def gradient(a, b, n):
    down = Image.linear_gradient('L').resize((n, n))
    t = ImageChops.add(down, down.transpose(Image.ROTATE_90), 2)
    return Image.composite(Image.new('RGB', (n, n), rgb(b)), Image.new('RGB', (n, n), rgb(a)), t)


XML = '''<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/art/home_buttons.py. -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">
    <background>
        <aapt:attr name="android:drawable">
            <shape android:shape="rectangle">
                <gradient android:angle="315" android:startColor="#%06X" android:endColor="#%06X" />
            </shape>
        </aapt:attr>
    </background>
    <foreground android:drawable="@drawable/%s_mark" />
</adaptive-icon>
'''


def main():
    done = []
    for d in ('drawable-nodpi', 'drawable-anydpi-v26'):
        os.makedirs(RES + d, exist_ok=True)
    for name, (draw, a, b) in SET.items():
        m = draw().m.resize((N, N), Image.LANCZOS)
        mark = Image.new('RGBA', (N, N), INK + (0,))
        mark.putalpha(m)
        mark.save(RES + 'drawable-nodpi/%s_mark.png' % name, optimize=True)
        whole = gradient(a, b, N)
        whole.paste(INK, mask=m)
        cut = (N - 288) // 2
        shape = Image.new('L', (288 * S, 288 * S), 0)
        ImageDraw.Draw(shape).rounded_rectangle([0, 0, 288 * S - 1, 288 * S - 1], 68 * S, fill=255)
        icon = whole.crop((cut, cut, cut + 288, cut + 288)).convert('RGBA')
        icon.putalpha(shape.resize((288, 288), Image.LANCZOS))
        icon.resize((192, 192), Image.LANCZOS).save(RES + 'drawable/%s.png' % name, optimize=True)
        done.append(icon)
        with open(RES + 'drawable-anydpi-v26/%s.xml' % name, 'w', newline='\n') as f:
            f.write(XML % (a, b, name))
    if len(sys.argv) > 1:
        sheet = Image.new('RGB', (len(done) * 230 + 20, 330), (42, 50, 90))
        for i, im in enumerate(done):
            big, small = im.resize((200, 200), Image.LANCZOS), im.resize((56, 56), Image.LANCZOS)
            sheet.paste(big, (20 + i * 230, 20), big)
            sheet.paste(small, (92 + i * 230, 250), small)
        sheet.save(sys.argv[1])


main()
