#!/usr/bin/env python3
"""Draws the two DRAWN directions for Detect's photo wall (FR1-d4), at a phone's and a tablet's true size.

These are mock-ups: nothing of them is built. The two real galleries (the classic one and the wall as built) are
photographed on the emulator by tools/cloud/emulator/scripts/detect_choice.sh, not drawn here.

    python -B tasks/screens/fr1-d4-gallery-choices-20261229/draw_choices.py

Needs Pillow. The moments' pictures are the same sixteen drawn scenes the emulator script seeds (its own code is run).
"""
import os
import re
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
FONTS = os.path.join(ROOT, "app", "src", "main", "res", "font")

BG, PANEL, CARD, LINE = (0, 0, 0), (17, 17, 20), (27, 27, 31), (44, 44, 53)
INK, DIM, FAINT = (228, 228, 231), (161, 161, 170), (113, 113, 122)
CYAN, DANGER = (53, 214, 245), (250, 61, 93)
KIND_INK = {"person": (53, 214, 245), "car": (255, 140, 40), "dog": (236, 64, 200), "cat": (236, 64, 200)}
KIND_WORD = {"person": "Person", "car": "Car", "dog": "Dog", "cat": "Cat"}
ICON = {"menu": 0xe5d2, "check": 0xe5ca, "close": 0xe5cd, "delete": 0xe872, "save": 0xe171, "share": 0xe80d, "tune": 0xe429,
        "person": 0xe7fd, "car": 0xe531, "pets": 0xe91d, "apps": 0xe5c3, "home": 0xe88a, "folder": 0xe2c7, "settings": 0xe8b8,
        "movie": 0xe02c, "school": 0xe80c, "biotech": 0xea3a, "right": 0xe5cc, "done_all": 0xe877}


def scenes():
    """The sixteen pictures of the emulator script, made by its own code: [(image, kind)]."""
    src = open(os.path.join(ROOT, "tools", "cloud", "emulator", "scripts", "detect_choice.sh"), encoding="utf-8").read()
    code = re.search(r"<<'PY'\n(.*?)\nPY\n", src, re.S).group(1)
    out = tempfile.mkdtemp(prefix="detect-choices-")
    gen = os.path.join(out, "gen.py")
    open(gen, "w", encoding="utf-8").write(code)
    subprocess.check_call([sys.executable, "-B", gen, out])
    return [(Image.open(os.path.join(out, "p%d.png" % i)).convert("RGB"), open(os.path.join(out, "p%d.kind" % i)).read()) for i in range(1, 17)]


class Screen:
    def __init__(self, w, h, density, name):
        self.w, self.h, self.k, self.name = w, h, density, name
        self.im = Image.new("RGB", (w, h), BG)
        self.d = ImageDraw.Draw(self.im)
        self.fonts = {}

    def dp(self, n):
        return int(round(n * self.k))

    def font(self, kind, size):
        key = (kind, size)
        if key not in self.fonts:
            file, weight = {"title": ("archivo_variable.ttf", 700), "body": ("plex_sans_variable.ttf", 400), "bold": ("plex_sans_variable.ttf", 600),
                            "mono": ("plex_mono_regular.ttf", None), "icon": ("materialicons.ttf", None)}[kind]
            f = ImageFont.truetype(os.path.join(FONTS, file), self.dp(size))
            if weight:
                try:
                    axes = f.get_variation_axes()
                    f.set_variation_by_axes([weight if a.get("name") in (b"Weight", "Weight") or i == 0 else a["default"] for i, a in enumerate(axes)])
                except Exception:
                    pass
            self.fonts[key] = f
        return self.fonts[key]

    def text(self, x, y, words, kind="body", size=14, ink=INK, anchor="la"):
        self.d.text((x, y), words, font=self.font(kind, size), fill=ink, anchor=anchor)

    def width(self, words, kind="body", size=14):
        return int(self.d.textlength(words, font=self.font(kind, size)))

    def icon(self, x, y, name, size=24, ink=DIM, anchor="mm"):
        self.d.text((x, y), chr(ICON[name]), font=self.font("icon", size), fill=ink, anchor=anchor)

    def box(self, x0, y0, x1, y1, fill, r=0, outline=None, width=1):
        self.d.rounded_rectangle((x0, y0, x1, y1), radius=self.dp(r), fill=fill, outline=outline, width=width)

    def picture(self, im, x0, y0, x1, y1, r=0):
        w, h = x1 - x0, y1 - y0
        s = max(w / im.width, h / im.height)
        big = im.resize((max(w, int(im.width * s + 1)), max(h, int(im.height * s + 1))), Image.LANCZOS)
        ox, oy = (big.width - w) // 2, (big.height - h) // 2
        tile = big.crop((ox, oy, ox + w, oy + h))
        if r:
            mask = Image.new("L", (w, h), 0)
            ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), radius=self.dp(r), fill=255)
            self.im.paste(tile, (x0, y0), mask)
        else:
            self.im.paste(tile, (x0, y0))

    def chip(self, x, y, words, on, sign=None):
        """A slanted chip as the app's; returns where the next one begins."""
        dp = self.dp
        w = self.width(words, "bold", 13) + dp(28) + (dp(22) if sign else 0)
        h, lean = dp(34), dp(9)
        self.d.polygon([(x + lean, y), (x + w + lean, y), (x + w, y + h), (x, y + h)], fill=CYAN if on else CARD)
        ink = (0, 0, 0) if on else DIM
        tx = x + dp(16)
        if sign:
            self.icon(tx + dp(6), y + h // 2, sign, 16, ink)
            tx += dp(22)
        self.text(tx, y + h // 2, words, "bold", 13, ink, "lm")
        return x + w + dp(10)

    def tick(self, cx, cy, on, r=11):
        r = self.dp(r)
        if on:
            self.d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=CYAN)
            self.icon(cx, cy, "check", 16, (0, 0, 0))
        else:
            self.d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(0, 0, 0), outline=INK, width=max(2, self.dp(1.5)))

    # ---- what every screen has
    def status(self):
        self.text(self.dp(16), self.dp(14), "8:01", "bold", 13, INK, "lm")
        self.box(self.w - self.dp(34), self.dp(8), self.w - self.dp(16), self.dp(20), DIM, 2)
        return self.dp(28)

    def nav(self):
        """The app's bottom bar, Detect chosen, over whatever was drawn there; returns its top."""
        dp = self.dp
        self.d.rectangle((0, self.h - dp(80), self.w, self.h), fill=BG)
        wide = min(self.w - dp(16), dp(480))
        x0, y1 = (self.w - wide) // 2, self.h - dp(14)
        y0 = y1 - dp(58)
        self.box(x0, y0, x0 + wide, y1, PANEL, 22)
        names = ["home", "folder", "school", "movie", "settings", "biotech"]
        step = wide / len(names)
        for i, n in enumerate(names):
            cx = int(x0 + step * (i + 0.5))
            if n == "biotech":
                self.box(cx - dp(22), y0 + dp(8), cx + dp(22), y0 + dp(34), CYAN, 13)
                self.icon(cx, y0 + dp(21), n, 20, (0, 0, 0))
                self.text(cx, y0 + dp(45), "Detect", "bold", 10, INK, "mm")
            else:
                self.icon(cx, (y0 + y1) // 2, n, 22, FAINT)
        return y0 - dp(8)

    def head(self, top, title, sub, signs=("menu",)):
        dp = self.dp
        self.text(dp(16), top + dp(22), title, "title", 20, INK, "lm")
        if sub:
            self.text(dp(16), top + dp(44), sub, "mono", 11, FAINT, "lm")
        x = self.w - dp(28)
        for s in signs:
            self.icon(x, top + dp(26), s, 24, DIM)
            x -= dp(48)
        return top + dp(62)

    def choosing_head(self, top, n, signs=()):
        dp = self.dp
        self.icon(dp(28), top + dp(26), "close", 24, INK)
        self.text(dp(60), top + dp(26), "%d chosen" % n, "title", 20, INK, "lm")
        x = self.w - dp(28)
        for s, ink in signs:
            self.icon(x, top + dp(26), s, 24, ink)
            x -= dp(52)
        return top + dp(62)

    def action_bar(self, n):
        """Save, Share, Delete in place of the bottom bar while pictures are chosen; returns its top."""
        dp = self.dp
        wide = min(self.w - dp(16), dp(480))
        x0, y1 = (self.w - wide) // 2, self.h - dp(14)
        y0 = y1 - dp(64)
        self.d.rectangle((0, self.h - dp(86), self.w, self.h), fill=BG)
        self.box(x0, y0, x0 + wide, y1, PANEL, 22, outline=LINE, width=max(1, dp(1)))
        for i, (sign, word, ink) in enumerate((("save", "Save to phone", INK), ("share", "Share", INK), ("delete", "Delete", DANGER))):
            cx = int(x0 + wide * (i + 0.5) / 3)
            self.icon(cx, y0 + dp(24), sign, 24, ink)
            self.text(cx, y0 + dp(48), word, "bold", 11, ink, "mm")
        return y0 - dp(8)

    def save(self):
        path = os.path.join(HERE, self.name + ".png")
        self.im.save(path, optimize=True)
        print(path, self.im.size)


DAYS = [("Today", [0, 1, 2]), ("Yesterday", [3, 4, 5, 6, 7]), ("Saturday, 26 December", [8, 9, 10, 11]), ("Friday, 25 December", [12, 13, 14, 15])]
TIMES = ["7:36 AM", "6:21 AM", "4:16 AM", "9:20 PM", "5:35 PM", "1:00 PM", "7:35 AM", "1:20 AM", "6:15 PM", "10:20 AM",
         "1:35 AM", "4:00 PM", "5:35 AM", "6:20 PM", "6:15 AM", "5:20 PM"]
SURE = [92, 86, 80, 74, 68, 62, 56, 93, 87, 81, 75, 69, 63, 57, 94, 88]


def filters(s, y, on="All"):
    x = s.dp(14)
    for words, sign in (("All  16", "apps"), ("Person  4", "person"), ("Vehicle  4", "car"), ("Pet  8", "pets")):
        x = s.chip(x, y, words, words.startswith(on), sign)
    return y + s.dp(34 + 16)


def rows(s, pics, chosen=None, tablet=False):
    """Direction C: every day is one row of large pictures that slides sideways."""
    dp = s.dp
    top = s.status()
    low = s.h - dp(86)
    y = s.choosing_head(top, len(chosen), (("done_all", DIM),)) if chosen else s.head(top, "Smart Detection", "16 pictures · 4 days · 1.2 MB")
    y = filters(s, y)
    cw = dp(300 if tablet else 236)
    ch = cw * 9 // 16
    for day, items in DAYS:
        if y + dp(40) > low:
            break
        s.text(dp(16), y + dp(10), day, "bold", 15, INK, "lm")
        s.text(dp(16) + s.width(day, "bold", 15) + dp(10), y + dp(11), "%d" % len(items), "mono", 12, FAINT, "lm")
        if chosen is not None and chosen:
            s.text(s.w - dp(16), y + dp(10), "Choose the day", "bold", 12, CYAN, "rm")
        elif len(items) * (cw + dp(10)) > s.w:
            s.icon(s.w - dp(18), y + dp(10), "right", 20, FAINT)
        y += dp(28)
        x = dp(14)
        for i in items:
            if x > s.w:
                break
            im, kind = pics[i]
            s.box(x, y, x + cw, y + ch + dp(46), CARD, 12)
            s.picture(im, x, y, x + cw, y + ch, 12)
            s.d.polygon([(x + cw - dp(18), y + ch), (x + cw, y + ch - dp(18)), (x + cw, y + ch)], fill=KIND_INK[kind])
            s.text(x + dp(12), y + ch + dp(16), KIND_WORD[kind], "bold", 14, INK, "lm")
            s.text(x + dp(12), y + ch + dp(33), "%s · %d%%" % (TIMES[i], SURE[i]), "mono", 11, FAINT, "lm")
            if chosen is not None and chosen:
                s.tick(x + dp(22), y + dp(22), i in chosen)
                if i in chosen:
                    s.box(x, y, x + cw, y + ch + dp(46), None, 12, outline=CYAN, width=max(2, dp(2)))
            x += cw + dp(10)
        y += ch + dp(46) + dp(18)
    if chosen:
        s.action_bar(len(chosen))
    else:
        s.nav()
    s.save()


def grid(s, pics, across, chosen=None, sheet=False):
    """Direction D: pictures only, close together, as a phone's own photo app."""
    dp = s.dp
    top = s.status()
    low = s.h if chosen else s.h - dp(80)
    if chosen:
        y = s.choosing_head(top, len(chosen), (("delete", DANGER), ("share", INK), ("save", INK)))
    else:
        y = s.head(top, "Smart Detection", "16 pictures · 1.2 MB", ("menu", "tune"))
    gap = dp(3)
    side = (s.w - gap * (across - 1)) // across
    for day, items in DAYS:
        if y + dp(40) > low:
            break
        s.text(dp(14), y + dp(16), day, "bold", 14, INK, "lm")
        if chosen:
            s.tick(s.w - dp(26), y + dp(16), all(i in chosen for i in items), 10)
        y += dp(34)
        for n, i in enumerate(items):
            col, line = n % across, n // across
            x0, y0 = col * (side + gap), y + line * (side + gap)
            im, kind = pics[i]
            s.picture(im, x0, y0, x0 + side, y0 + side)
            s.d.polygon([(x0 + side - dp(16), y0 + side), (x0 + side, y0 + side - dp(16)), (x0 + side, y0 + side)], fill=KIND_INK[kind])
            if chosen:
                if i in chosen:
                    s.d.rectangle((x0, y0, x0 + side - 1, y0 + side - 1), outline=CYAN, width=max(3, dp(3)))
                s.tick(x0 + dp(20), y0 + dp(20), i in chosen, 10)
        y += ((len(items) + across - 1) // across) * (side + gap) + dp(10)
    if not chosen:
        s.nav()
    if sheet:
        veil = Image.new("RGB", s.im.size, (0, 0, 0))
        s.im = Image.blend(s.im, veil, 0.55)
        s.d = ImageDraw.Draw(s.im)
        wide = min(s.w, dp(520))
        x0 = (s.w - wide) // 2
        y0 = s.h - dp(456)
        s.box(x0, y0, x0 + wide, s.h + dp(30), PANEL, 22)
        s.box(x0 + wide // 2 - dp(18), y0 + dp(10), x0 + wide // 2 + dp(18), y0 + dp(14), LINE, 2)
        s.text(x0 + dp(20), y0 + dp(42), "Show", "title", 20, INK, "lm")
        s.text(x0 + wide - dp(20), y0 + dp(42), "5 of 16 pictures", "mono", 12, FAINT, "rm")
        y = y0 + dp(74)
        for label, options, on in (("WHAT", ("Everything", "Person", "Vehicle", "Pet"), 3), ("WHEN", ("Any day", "Today", "This week"), 0),
                                   ("HOW SURE", ("Any", "Over 70%", "Over 90%"), 1), ("ORDER", ("Newest first", "Oldest first", "Surest first"), 0)):
            s.text(x0 + dp(20), y, label, "mono", 11, FAINT, "lm")
            x = x0 + dp(18)
            for n, o in enumerate(options):
                x = s.chip(x, y + dp(14), o, n == on)
            y += dp(78)
        s.box(x0 + dp(18), y + dp(2), x0 + wide - dp(18), y + dp(46), CYAN, 12)
        s.text(x0 + wide // 2, y + dp(24), "Show 5 pictures", "bold", 15, (0, 0, 0), "mm")
    s.save()


def main():
    pics = scenes()
    phone, tablet = (1080, 2160, 2.75), (2560, 1800, 2.0)          # the emulator's phone and tablet
    chosen = {1, 3, 4}
    rows(Screen(*phone, "c_rows_phone"), pics)
    rows(Screen(*phone, "c_rows_phone_choosing"), pics, chosen)
    rows(Screen(*tablet, "c_rows_tablet"), pics, tablet=True)
    rows(Screen(*tablet, "c_rows_tablet_choosing"), pics, chosen, tablet=True)
    grid(Screen(*phone, "d_grid_phone"), pics, 3)
    grid(Screen(*phone, "d_grid_phone_choosing"), pics, 3, chosen | {5, 6, 7})
    grid(Screen(*phone, "d_grid_phone_filters"), pics, 3, sheet=True)
    grid(Screen(*tablet, "d_grid_tablet"), pics, 8)
    grid(Screen(*tablet, "d_grid_tablet_choosing"), pics, 8, chosen | {5, 6, 7})
    grid(Screen(*tablet, "d_grid_tablet_filters"), pics, 8, sheet=True)


if __name__ == "__main__":
    main()
