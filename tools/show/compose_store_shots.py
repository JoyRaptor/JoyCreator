"""SH2-g: the Play store pictures, from raw screens of the app.

Usage:  python -B tools/show/compose_store_shots.py <folder with the raw screens> [out folder]
        (default out: tasks/show/store-drafts)

phone_<name>.png   -> store_<n>_<name>.jpg, 1080 x 1920: a colour field, a few words, the real screen below, large.
tablet_<name>.png  -> tablet_<n>_<name>.jpg, 1920 x 1080 or 1080 x 1920: the screen alone (Play: no added words on tablets).
pop_<name>.png     -> laid over the screen's edge: a piece of the same screen or the same character, see-through round it.

The screens are never redrawn or stretched, only scaled. The words are Archivo, the app's own display face, and the slanted
bands are the app's own slant: laid side by side the pictures are one long ribbon. Rules: tasks/show/STORE_SHOTS.md
(words under a fifth of the picture; no device frames; no "free", prices, "best" or "new"). Rendered by this PC's Edge.
"""
import os
import subprocess
import sys
import tempfile

from PIL import Image

W, H = 1080, 1920
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
FONT = os.path.join(ROOT, "app", "src", "main", "res", "font", "archivo_variable.ttf")
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"

# name, words (one line each), the field's two colours (the room's own), the band's colour, the words' size, the screen's width
SHOTS = [
    ("joybrush", ["PAINT IN", "THICK OIL"], "#ff5a3c", "#ffb03a", "#d4145a", 168, 940),
    ("avatar", ["MAKE YOUR", "DRAWING MOVE"], "#cc27ff", "#7a35f5", "#ff2f92", 119, 940),
    ("studio", ["TELL JOYBOT", "WHAT TO CUT"], "#0fae8a", "#5fe08a", "#0b6f8f", 142, 760),
    ("musicscape", ["SEE YOUR", "MUSIC"], "#ff7a1a", "#ff2f6d", "#7a1fd0", 178, 940),
    ("titlescreen", ["TITLES LIKE", "A FILM POSTER"], "#2d5bff", "#19b8f0", "#5a22d6", 123, 940),
    ("fan", ["RECORD AND DRAW", "ON ANY SCREEN"], "#ff2f5e", "#ff008c", "#8a1be0", 99, 940),
    ("camera", ["FILM IT.", "THEN CUT IT."], "#5c43fd", "#4397fd", "#e01f8a", 142, 720),
]
TOP = 400          # where the screen starts


def url(p):
    return "file:///" + os.path.abspath(p).replace("\\", "/").replace("+", "%2B")


def page(k, raw, pop):
    name, words, a, b, band, size, wide = SHOTS[k]
    im = Image.open(raw)
    height = round(wide * im.height / im.width)
    # the ribbon: one zigzag over all the pictures; each shows its own stretch of it
    y = [1500, 860, 1420, 900, 1480, 820, 1380, 960]
    ribbon = "".join('<polygon points="0,%d %d,%d %d,%d 0,%d" fill="%s" opacity="%s"/>' % (
        y[k] + o, W, y[k + 1] + o, W, y[k + 1] + o + t, y[k] + o + t, c, op)
        for o, t, c, op in ((0, 330, band, ".92"), (345, 34, "#ffffff", ".85"), (-52, 26, "#ffffff", ".25")))
    lift = '<img class="pop" src="%s">' % url(pop) if pop else ""
    return """<!doctype html><meta charset="utf-8"><style>
@font-face { font-family: Joy; src: url("%s"); font-weight: 100 900; }
body { margin: 0; width: %dpx; height: %dpx; overflow: hidden; position: relative; background: linear-gradient(168deg, %s, %s); }
svg, .pop { position: absolute; left: 0; top: 0; }
h1 { position: absolute; left: 0; right: 0; top: 0; height: %dpx; margin: 0; display: flex; flex-direction: column; justify-content: center;
     align-items: center; font: 900 %dpx/.93 Joy; letter-spacing: -.028em; color: #fff; text-shadow: 0 5px 26px rgba(20,0,40,.28); }
h1 span { white-space: nowrap; }
.screen { position: absolute; left: %dpx; top: %dpx; width: %dpx; height: %dpx; border-radius: 54px; overflow: hidden;
     box-shadow: 0 34px 90px rgba(10,0,30,.55), 0 6px 18px rgba(10,0,30,.4); }
.screen img { width: 100%%; display: block; }
.pop { width: %dpx; }
</style><svg width="%d" height="%d">%s</svg><h1>%s</h1><div class="screen"><img src="%s"></div>%s""" % (
        url(FONT), W, H, a, b, TOP - 6, size, (W - wide) // 2, TOP, wide, height, W, W, H, ribbon,
        "".join("<span>%s</span>" % w for w in words), url(raw), lift)


def snap(html, out):
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as d:
        src, png = os.path.join(d, "p.html"), os.path.join(d, "p.png")
        with open(src, "w", encoding="utf-8") as f:
            f.write(html)
        subprocess.run([EDGE, "--headless", "--disable-gpu", "--allow-file-access-from-files", "--hide-scrollbars",
                        "--force-device-scale-factor=1", "--user-data-dir=" + os.path.join(d, "u"), "--window-size=%d,%d" % (W, H),
                        "--virtual-time-budget=5000", "--screenshot=" + png, url(src)],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        with Image.open(png) as im:
            im.convert("RGB").crop((0, 0, W, H)).save(out, "JPEG", quality=93, subsampling=0)


def tablet(raw, out):
    im = Image.open(raw).convert("RGB")
    w, h = (1920, 1080) if im.width > im.height else (1080, 1920)
    if im.width * h != im.height * w:
        raise SystemExit("%s is %d x %d, not 16:9: take it at that shape, a screen is never cut or stretched" % (raw, im.width, im.height))
    im.resize((w, h), Image.LANCZOS).save(out, "JPEG", quality=93, subsampling=0)


def main(src, out):
    os.makedirs(out, exist_ok=True)
    made = []
    for k, shot in enumerate(SHOTS):
        for kind in ("phone", "tablet"):
            raw = os.path.join(src, "%s_%s.png" % (kind, shot[0]))
            if not os.path.isfile(raw):
                continue
            to = os.path.join(out, "%s_%d_%s.jpg" % ("store" if kind == "phone" else "tablet", k + 1, shot[0]))
            if kind == "phone":
                pop = os.path.join(src, "pop_%s.png" % shot[0])
                snap(page(k, raw, pop if os.path.isfile(pop) else None), to)
            else:
                tablet(raw, to)
            made.append(to)
    print("\n".join(made))
    return 0 if made else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else os.path.join(ROOT, "tasks", "show", "store-drafts")))
