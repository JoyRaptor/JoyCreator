"""SH2-g: drafts of the store's wide banner (1024 x 500) and icon (512 x 512).

Usage:  python -B tools/show/compose_store_art.py <raw folder> <art folder> [out folder]
        raw: the raw screens compose_store_shots.py reads, and painting.png (the thick oil painting alone, no buttons on it)
        art: the project's art folder, with the app icon and Joybot's own drawings

Banner rules (tasks/show/STORE_SHOTS.md): nothing that matters near the edges, no picture of a phone, no "free" or "new",
not a copy of the icon. The same slanted ribbon, colours and letters as the seven phone pictures. Drafts: nothing is uploaded.
"""
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw

import compose_store_shots as shots

W, H = 1024, 500
CSS = """<!doctype html><meta charset="utf-8"><style>
@font-face { font-family: Joy; src: url("%s"); font-weight: 100 900; }
body { margin: 0; width: %dpx; height: %dpx; overflow: hidden; position: relative; }
body > * { position: absolute; }
.pane { left: 0; top: 0; width: %dpx; height: %dpx; background-repeat: no-repeat; }
h1 { margin: 0; font: 900 84px/.95 Joy; letter-spacing: -.028em; color: #fff; text-shadow: 0 4px 20px rgba(20,0,40,.35); }
h1 span { display: block; white-space: nowrap; }
svg { left: 0; top: 0; }
.bot { filter: drop-shadow(0 16px 22px rgba(20,0,40,.5)); }
</style>""" % (shots.url(shots.FONT), W, H, W, H)
WORDS = "<span>PAINT.</span><span>ANIMATE.</span><span>EDIT.</span>"


def poly(points, fill, opacity=1):
    return '<polygon points="%s" fill="%s" opacity="%s"/>' % (" ".join("%d,%d" % p for p in points), fill, opacity)


def slants(*bars):
    """Upright bars leaning the house way: (x at the bottom, width, colour, opacity)."""
    lean = 130
    return '<svg width="%d" height="%d">%s</svg>' % (W, H, "".join(
        poly([(x + lean, 0), (x + lean + w, 0), (x + w, H), (x, H)], c, o) for x, w, c, o in bars))


def painting(raw, art):
    """The painting, and the three words on a slanted field."""
    return CSS + '<div class="pane" style="background-image:url(%s);background-size:900px auto;background-position:-24px -2px"></div>' % (
        shots.url(os.path.join(raw, "painting.png"))) + (
        '<svg width="%d" height="%d"><defs><linearGradient id="g" x1="0" y1="0" x2=".4" y2="1"><stop offset="0" stop-color="#ff008c"/>'
        '<stop offset="1" stop-color="#cc27ff"/></linearGradient></defs>%s%s%s</svg>' % (
            W, H, poly([(620, 0), (W, 0), (W, H), (490, H)], "url(#g)"),
            poly([(596, 0), (612, 0), (482, H), (466, H)], "#ffffff", .9), poly([(572, 0), (588, 0), (458, H), (442, H)], "#ffffff", .3))
    ) + '<h1 style="left:606px;top:156px;font-size:66px">%s</h1>' % WORDS


def three_rooms(raw, art):
    """Three rooms side by side, slanted, and Joybot in front. No words."""
    def pane(pic, size, at, corners):
        return '<div class="pane" style="background-image:url(%s);background-size:%s;background-position:%s;clip-path:polygon(%s)"></div>' % (
            shots.url(os.path.join(raw, pic)), size, at, ",".join("%dpx %dpx" % c for c in corners))
    return CSS + pane("painting.png", "980px auto", "-150px -30px", [(0, 0), (426, 0), (296, H), (0, H)]) \
        + pane("phone_avatar.png", "640px auto", "300px -112px", [(426, 0), (756, 0), (626, H), (296, H)]) \
        + pane("tablet_musicscape.png", "1230px auto", "-20px -86px", [(756, 0), (W, 0), (W, H), (626, H)]) \
        + slants((289, 14, "#ffffff", .92), (619, 14, "#ffffff", .92)) \
        + '<img class="bot" style="left:716px;top:118px;width:250px" src="%s">' % shots.url(os.path.join(art, JOYBOT))


JOYBOT = "Joybot-sprite-assets/Polished character referances for generation/Joybot-arms-up.png"


def joybot(raw, art):
    """The three words, Joybot, and the pictures' ribbon behind him."""
    return CSS + '<div class="pane" style="background:linear-gradient(168deg,#cc27ff,#7a35f5)"></div>' \
        '<svg width="%d" height="%d">%s</svg>' % (W, H, poly([(0, 470), (W, 90), (W, 300), (0, 680)], "#ff2f92", .92)
                                                  + poly([(0, 690), (W, 310), (W, 330), (0, 710)], "#ffffff", .85)
                                                  + poly([(0, 438), (W, 58), (W, 74), (0, 454)], "#ffffff", .25)) \
        + '<h1 style="left:100px;top:115px;font-size:95px">%s</h1>' % WORDS \
        + '<img class="bot" style="left:592px;top:32px;width:420px" src="%s">' % shots.url(os.path.join(art, JOYBOT))


def snap(html, out):
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as d:
        src, png = os.path.join(d, "p.html"), os.path.join(d, "p.png")
        with open(src, "w", encoding="utf-8") as f:
            f.write(html)
        subprocess.run([shots.EDGE, "--headless", "--disable-gpu", "--allow-file-access-from-files", "--hide-scrollbars",
                        "--force-device-scale-factor=1", "--user-data-dir=" + os.path.join(d, "u"), "--window-size=%d,%d" % (W, H + 200),
                        "--virtual-time-budget=5000", "--screenshot=" + png, shots.url(src)],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        with Image.open(png) as im:
            im.convert("RGB").crop((0, 0, W, H)).save(out, "JPEG", quality=94, subsampling=0)


def icons(art, out):
    """The app's own icon, square to the corners: the store rounds them itself (a fifth of the side)."""
    im = Image.open(os.path.join(art, "JoyCreator-icon-expanse.png")).convert("RGB")
    ground = (14, 10, 26)                                   # the app icon's own ground
    mask = Image.new("L", im.size, 0)
    x0, y0, x1, y1 = FRAME = (32, 34, 992, 992)
    ImageDraw.Draw(mask).rounded_rectangle(FRAME, 184, fill=255)
    whole = Image.new("RGB", im.size, ground)
    whole.paste(im, (0, 0), mask)
    whole.resize((512, 512), Image.LANCZOS).save(os.path.join(out, "icon_a_framed.png"))
    # the neon frame right at the store's own rounded edge
    whole.crop((x0, y0, x1, y1)).resize((512, 512), Image.LANCZOS).save(os.path.join(out, "icon_b_to_the_edge.png"))


def main(raw, art, out):
    os.makedirs(out, exist_ok=True)
    for k, make in enumerate((painting, three_rooms, joybot)):
        snap(make(raw, art), os.path.join(out, "banner_%s_%s.jpg" % ("abc"[k], make.__name__)))
    icons(art, out)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else os.path.join(shots.ROOT, "tasks", "show", "store-drafts")))
