"""Reads an access walk (access.py) and says what would stop someone who sees, hears or moves differently.

  python access_faults.py <folder of a run> [kind ...]      The folder holds the pictures and access/*.xml. Needs Pillow.

NONAME   a button a screen reader can only call "button"
SIGN     its name is a sign or an icon's own word (a screen reader reads "multiplication sign", or "arrow underscore back")
FINGER   only a finger works it: a screen reader's double tap does nothing there
CHOSEN   one of a row is lit, and the screen reader isn't told which
CUT      words cut off: end = three dots, below = lines that don't fit, side = wider than its room, edge = under an edge
SMALL    a button under 32 dp one way (Google asks for 48; those between are counted, not listed)
REACH    a button half or more off the screen (or under its parent's edge) with nothing to scroll it into view
FAINT    words with less than 3:1 between them and what is behind them (4.5:1 is Google's line for small words)

Each fault is said once, with the first picture that shows it. A list to look at with the pictures, not a verdict.
"""
import collections
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

from PIL import Image

DP = 315 / 160.0
WIDE = 1080 / DP            # the screen's narrow side in dp; a walk on another phone leaves access/dpwide.txt


class V:
    def __init__(self, e, up):
        g = e.get
        self.up, self.kids = up, []
        self.b = tuple(map(int, re.findall(r"-?\d+", g("bounds"))))
        self.id = (g("resource-id") or "").split("/")[-1]
        self.cls = (g("class") or "").split(".")[-1]
        self.told, self.state, self.cut = (g("told") or "").strip(), g("state") or "", g("cut") or ""
        self.press = g("press") == "true" or g("clickable") == "true"
        self.hold, self.on, self.able = g("hold") == "true", g("on") == "true", g("enabled") != "false"
        self.quiet, self.hidden = g("quiet") == "true", g("hidden") == "true"
        self.parts, self.unseen = g("parts") == "true", g("unseen") == "true"
        self.touch, self.text, self.ink, self.px = g("touch") == "true", (g("text") or "").strip(), g("ink"), int(g("px") or 0)
        self.scrolls = bool(re.search("Scroll|Recycler|Pager|ListView|GridView", g("class") or ""))
        s = up.seen if up else (0, 0, 10 ** 6, 10 ** 6)
        self.seen = (max(s[0], self.b[0]), max(s[1], self.b[1]), min(s[2], self.b[2]), min(s[3], self.b[3]))

    w = property(lambda s: s.b[2] - s.b[0])
    h = property(lambda s: s.b[3] - s.b[1])

    def ups(self):
        u = self.up
        while u:
            yield u
            u = u.up

    def all(self):
        yield self
        for k in self.kids:
            yield from k.all()

    def visible(self):
        a, b, c, d = self.seen
        return c - a > 4 and d - b > 4 and not self.unseen and not any(u.unseen for u in self.ups())

    def said(self):
        """What a screen reader says on this button: its own words, or those inside it that have no button of their own."""
        if self.told and not self.quiet:
            return self.told
        out = []
        for k in self.kids:
            if not k.press and not k.hidden and k.w > 0 and k.h > 0:
                out.append(k.said())
        return ", ".join(x for x in out if x)


SPOKEN = {"menu", "undo", "redo", "flip", "delete", "download", "search", "folder", "backup", "translate", "animation", "apps",
          "movie", "cast", "palette", "brush", "smartphone", "videocam", "dashboard", "close", "check", "add", "remove", "tune",
          "pause", "build", "mic", "stop", "edit", "share", "crop", "layers", "lock", "image", "photo", "info", "help", "send"}


def icon(words):
    """An icon font's own word: arrow_back is drawn as an arrow, and must not be read out as words."""
    return bool(re.fullmatch(r"[a-z0-9]+(_[a-z0-9]+)+", words)) or words in SPOKEN


def read(path):
    out = []

    def walk(e, up):
        v = V(e, up)
        if up:
            up.kids.append(v)
        for c in e.findall("node"):
            walk(c, v)
        return v
    for e in ET.parse(path).getroot().findall("node"):
        out.append(walk(e, None))
    return out


def front(roots, w, h):
    """What a person can reach: the front window, less what a whole-screen page drawn later covers."""
    roots = [r for r in roots if any(v.told for v in r.all())] or roots
    r = roots[-1]
    vs, cut = list(r.all()), 0
    for i, v in enumerate(vs):
        if v.press and v.up and v.w >= w * .98 and v.h >= h * .9 and not v.scrolls:
            cut = i
    return vs[cut:]


def light(c):
    f = [(x / 255 / 12.92 if x <= 10 else ((x / 255 + .055) / 1.055) ** 2.4) for x in c]
    return .2126 * f[0] + .7152 * f[1] + .0722 * f[2]


def contrast(a, b):
    x, y = sorted((light(a), light(b)), reverse=True)
    return (x + .05) / (y + .05)


def behind(im, box):
    """The commonest colour in a box, in steps of 8."""
    x0, y0, x1, y1 = max(0, box[0]), max(0, box[1]), min(im.width, box[2]), min(im.height, box[3])
    if x1 - x0 < 3 or y1 - y0 < 3:
        return None
    n = collections.Counter()
    for x in range(x0, x1, max(1, (x1 - x0) // 40)):
        for y in range(y0, y1, max(1, (y1 - y0) // 20)):
            p = im.getpixel((x, y))
            n[tuple(c // 8 * 8 for c in p)] += 1
    c, k = n.most_common(1)[0]
    return c, k / sum(n.values())


def lit(c):
    return max(c) - min(c) > 90 and max(c) > 120


def faults(path, picture):
    global DP
    im = Image.open(picture).convert("RGB")
    DP = min(im.size) / WIDE              # some walks halve the screen's size and its density
    every = front(read(path), im.width, im.height)
    vs = [v for v in every if v.visible()]
    out, middling = [], 0
    for v in every:
        a, b, c, d = v.seen
        c, d = min(c, im.width), min(d, im.height)
        if v.press and v.able and v.w > 8 and v.h > 8 and v.said() and not v.unseen \
                and not any(u.unseen or u.scrolls for u in v.ups()) and max(0, c - a) * max(0, d - b) < v.w * v.h / 2:
            out.append(("REACH", v.id or v.cls, v.said()[:50], v))
    for v in vs:
        deaf = v.hidden or any(u.hidden for u in v.ups())
        page = v.w >= im.width * .95 and v.h >= im.height * .6
        name = v.said()
        who = v.id or v.cls
        if v.press and v.able and not page and v.w > 8 and v.h > 8:
            whole = v.seen == v.b
            deaf = deaf or v.quiet
            if not deaf and not name and not v.parts and not re.search("List|Recycler", v.cls):
                out.append(("NONAME", who, "", v))
            elif not deaf and not v.parts and (not re.search(r"\w", name) or icon(name) and name == name.lower() or any("_" in x and icon(x) for x in name.split(", "))):
                out.append(("SIGN", who, name, v))
            if whole and min(v.w, v.h) < 31.5 * DP:
                out.append(("SMALL", who, "%s  %d x %d dp" % (name[:40], v.w / DP, v.h / DP), v))
            elif whole and min(v.w, v.h) < 47 * DP:
                middling += 1
        if v.touch and not v.press and not v.scrolls and not page and not deaf and not v.parts and v.w > 20 and v.h > 20 \
                and not any(k.press or k.scrolls for k in v.all()) and not any(u.press for u in v.ups()):
            out.append(("FINGER", who, (v.told or v.cls)[:60], v))
        if v.text and v.h > 0 and not icon(v.text):
            inside = not any(u.scrolls for u in v.ups())
            if v.cut and v.cut != "marquee" and not (v.cut == "side" and v.h > 2 * v.px):
                out.append(("CUT", who, "%s: %s" % (v.cut, v.text[:70].replace("\n", " / ")), v))
            elif inside and v.b[2] <= im.width and ((v.seen[3] - v.seen[1]) < v.h * .75 or (v.seen[2] - v.seen[0]) < v.w * .9):
                out.append(("CUT", who, "edge: " + v.text[:70].replace("\n", " / "), v))
            if v.ink and int(v.ink[:2], 16) > 20 and v.seen[2] <= im.width and v.seen[3] <= im.height:
                b = behind(im, v.seen)
                if b and b[1] > .4:
                    a = int(v.ink[:2], 16) / 255
                    ink = [int(v.ink[k:k + 2], 16) * a + b[0][m] * (1 - a) for m, k in enumerate((2, 4, 6))]
                    r = contrast(ink, b[0])
                    if r < 3 and v.able:
                        out.append(("FAINT", who, "%.1f to 1  %s" % (r, v.text[:50].replace("\n", " / ")), v))
        # a row of buttons with one lit, and nobody told
        row = [k for k in v.kids if k.press and k.visible()]
        if 2 <= len(row) <= 9 and not deaf and not any(x.on or x.state for k in row for x in k.all()):
            cs = [behind(im, k.seen) for k in row]
            on = [k for k, c in zip(row, cs) if c and lit(c[0])]
            if len(on) == 1 and not re.search("selected|chosen|picked|, on", on[0].said(), re.I):
                out.append(("CHOSEN", v.id or on[0].id or v.cls, "%s of %s" % (on[0].said()[:30], " | ".join(k.said()[:16] for k in row)), on[0]))
    return out, middling


def main():
    global WIDE
    sys.stdout.reconfigure(encoding="utf-8")
    if os.path.exists(sys.argv[1] + "/access/dpwide.txt"):
        WIDE = float(open(sys.argv[1] + "/access/dpwide.txt").read())
    folder, kinds = sys.argv[1], [k.upper() for k in sys.argv[2:]]
    seen, count, mid = {}, collections.Counter(), 0
    for path in sorted(glob.glob(folder + "/access/*.xml")):
        name = os.path.splitext(os.path.basename(path))[0]
        pic = "%s/%s.png" % (folder, name)
        if not os.path.exists(pic):
            continue
        fs, m = faults(path, pic)
        mid += m
        for kind, who, what, v in fs:
            key = (kind, who, re.sub(r"\d+", "0", what) if kind != "SMALL" else what.split("  ")[0] or v.b)
            if key not in seen:
                seen[key] = (name, v.b, what)
                count[kind] += 1
    for kind in ("NONAME", "SIGN", "FINGER", "CHOSEN", "CUT", "REACH", "SMALL", "FAINT"):
        if kinds and kind not in kinds:
            continue
        print("== %s: %d" % (kind, count[kind]))
        for (k, who, _), (name, b, what) in seen.items():
            if k == kind:
                print("   [%s] %s  %s  %s" % (name, who, what, b))
    print("== buttons between 32 and 48 dp, over every picture: %d" % mid)


if __name__ == "__main__":
    main()
