"""Does every exported file look like the canvas?  python -B tools/exports_match_canvas.py <exports folder> [out folder]

The folder is what jb_exports.sh leaves (ExportsBench). Each file is opened by another program's reader: Pillow for the
pictures and the Photoshop file's flat picture, psd-tools for its layers, the layers of the OpenRaster file put together
here, Edge or Chrome for the SVG. The PNG is compared with what the screen showed (screen.png, on paper) and with the
canvas's own tiles (canvas.png); every other file with the PNG. Pictures of what differs go to the out folder.
Needs Pillow, numpy and psd-tools.
"""
import io
import json
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageSequence

sys.path.insert(0, str(Path(__file__).parent))
from svg_matches_png import BROWSERS, draw, premultiplied, wrong  # noqa: E402

Image.MAX_IMAGE_PIXELS = None
bad = 0
OUT = Path(".")


def say(ok, name, words):
    global bad
    bad += not ok
    print(f"{'ok  ' if ok else 'FAIL'} {name}: {words}")


def sheet(name, *pictures):
    w = sum(p.width for p in pictures)
    s = Image.new("RGB", (w, max(p.height for p in pictures)), "white")
    x = 0
    for p in pictures:
        s.paste(p.convert("RGB") if p.mode != "RGBA" else p, (x, 0), p if p.mode == "RGBA" else None)
        x += p.width
    s.save(OUT / (name.replace("/", "_") + ".png"))


def same(name, a, b, near, share):
    """a and b, straight RGBA: at most [share] of the painted pixels further apart than [near] of 255 (premultiplied)."""
    if a.size != b.size:
        return say(False, name, f"{b.size} for {a.size}")
    d = np.abs(premultiplied(a.convert("RGBA")) - premultiplied(b.convert("RGBA"))).max(axis=2)
    painted = max(1, int((np.asarray(a.convert("RGBA"))[..., 3] > 0).sum()))
    n = int((d > near).sum())
    ok = n <= share * painted
    say(ok, name, f"{n} of {painted} px more than {near} apart, the worst {d.max():.0f}")
    if not ok:
        sheet(name, a, b, Image.fromarray(np.clip(d * 4, 0, 255).astype(np.uint8)))


def white(im):
    return Image.alpha_composite(Image.new("RGBA", im.size, "white"), im.convert("RGBA"))


def ora(path):
    """(merged, layers put together); only plain and multiply blends are made here."""
    z = zipfile.ZipFile(path)
    stack = ET.fromstring(z.read("stack.xml"))
    size = (int(stack.get("w")), int(stack.get("h")))
    out = np.zeros((size[1], size[0], 4), np.float64)
    for l in reversed(list(stack.iter("layer"))):
        if l.get("visibility", "visible") != "visible":
            continue
        im = Image.new("RGBA", size)
        im.paste(Image.open(io.BytesIO(z.read(l.get("src")))).convert("RGBA"), (int(l.get("x", 0)), int(l.get("y", 0))))
        s = np.asarray(im, np.float64) / 255
        sa = s[..., 3:] * float(l.get("opacity", 1))
        ba = out[..., 3:]
        bc = out[..., :3]
        op = l.get("composite-op", "svg:src-over")
        assert op in ("svg:src-over", "svg:multiply"), op
        mixed = s[..., :3] * bc if op == "svg:multiply" else s[..., :3]
        cs = (1 - ba) * s[..., :3] + ba * mixed
        oa = sa + ba * (1 - sa)
        out = np.concatenate([np.where(oa > 0, (sa * cs + (1 - sa) * ba * bc) / np.maximum(oa, 1e-9), 0), oa], axis=2)
    return Image.open(io.BytesIO(z.read("mergedimage.png"))).convert("RGBA"), Image.fromarray(np.round(out * 255).astype(np.uint8), "RGBA")


def screen(d):
    """The page as the screen showed it and the PNG on its paper, both at the smaller of the two sizes."""
    at = json.loads((d / "screen.json").read_text())
    shot = Image.open(d / "screen.png").convert("RGBA")
    page = Image.open(d / "paper.png").convert("RGBA")
    x0, y0, x1, y1 = (at[k] for k in ("x0", "y0", "x1", "y1"))
    scale = (x1 - x0) / page.width
    a = max(0, int(-x0 / scale + .999)), max(0, int(-y0 / scale + .999))
    b = min(page.width, int((shot.width - x0) / scale)), min(page.height, int((shot.height - y0) / scale))
    size = max(1, round((b[0] - a[0]) * min(1, scale))), max(1, round((b[1] - a[1]) * min(1, scale)))
    cut = page.crop((*a, *b)).resize(size, Image.BOX)
    seen = shot.resize(size, Image.BOX, box=(x0 + a[0] * scale, y0 + a[1] * scale, x0 + b[0] * scale, y0 + b[1] * scale))
    return seen, cut


def case(d, browser):
    n = d.name
    plain = Image.open(d / "plain.png").convert("RGBA")
    if (d / "canvas.png").exists():
        same(f"{n}/png is the tiles", Image.open(d / "canvas.png"), plain, 1, 0)
    seen, cut = screen(d)
    # A scaled page is filtered by the screen another way than here: near is near enough along the edges.
    a, b = np.asarray(seen, np.float32), np.asarray(cut, np.float32)
    off = wrong(a, b) | wrong(b, a)
    painted = max(1, int((np.asarray(plain)[..., 3] > 0).sum() * seen.width * seen.height / (plain.width * plain.height)))
    ok = off.sum() <= .002 * painted
    say(ok, f"{n}/png is the screen", f"{int(off.sum())} of {painted} painted px differ, seen at {seen.size}")
    if not ok:
        sheet(f"{n}/screen", seen, cut, Image.fromarray((off * 255).astype(np.uint8)))
    same(f"{n}/jpeg", white(plain), Image.open(d / "plain.jpg"), 40, .02)
    same(f"{n}/webp", white(plain), Image.open(d / "plain.webp"), 40, .02)
    from psd_tools import PSDImage
    psd = PSDImage.open(d / "plain.psd")
    same(f"{n}/psd flat picture", plain, psd.topil().convert("RGBA"), 2, 0)
    same(f"{n}/psd layers", plain, psd.composite(force=True).convert("RGBA"), 4, .001)
    merged, layers = ora(d / "plain.ora")
    same(f"{n}/ora flat picture", plain, merged, 1, 0)
    same(f"{n}/ora layers", plain, layers, 4, .001)
    drawn = draw(browser, d / "plain.svg", plain.size, OUT / f"{n}_svg.png")
    a, b = premultiplied(plain), premultiplied(drawn)
    off = wrong(a, b) | wrong(b, a)
    painted = max(1, int((a[..., 3] > 0).sum()))
    text = (d / "plain.svg").read_text(encoding="utf-8")
    # An outline has one crisp edge; a brush 200 px wide has a soft one some px across, and only that rim may differ.
    ok = off.sum() <= max(2, (.03 if n == "huge" else .002) * painted)
    say(ok, f"{n}/svg", f"{int(off.sum())} of {painted} px differ; {text.count('<path')} outlines, {text.count('<image')} pictures")
    if not ok:
        sheet(f"{n}/svg_differs", plain, drawn, Image.fromarray((off * 255).astype(np.uint8)))


def frames(d):
    want = [Image.open(p).convert("RGBA") for p in sorted(d.glob("canvas_*.png"))]
    pngs = [Image.open(p).convert("RGBA") for p in sorted(d.glob("png_frames__*.png"))]
    say(len(pngs) == len(want) > 0, "frames/count", f"{len(pngs)} PNG frames for {len(want)}")
    for i, (a, b) in enumerate(zip(want, pngs)):
        same(f"frames/png {i}", a, b, 1, 0)
    for i, a in enumerate(want):
        same(f"frames/saved and reopened {i}", a, Image.open(d / f"reopened_{i}.png"), 1, 0)
    big = Image.open(next(d.glob("sprite_sheet__*.png"))).convert("RGBA")
    w, h = want[0].size
    cols = big.width // w
    for i, a in enumerate(want):
        x, y = i % cols * w, i // cols * h
        same(f"frames/sheet {i}", a, big.crop((x, y, x + w, y + h)), 1, 0)
    gif = [f.convert("RGBA") for f in ImageSequence.Iterator(Image.open(next(d.glob("gif__*.gif"))))]
    say(len(gif) == len(want), "frames/gif count", f"{len(gif)}")
    for i, (a, b) in enumerate(zip(want, gif)):
        # a GIF's edge is there or not there: compared on white, one pixel's grace
        p, q = np.asarray(white(a), np.float32), np.asarray(white(b), np.float32)
        off = wrong(p, q) & wrong(q, p)
        painted = int((np.asarray(a)[..., 3] > 0).sum())
        say(off.sum() <= .02 * painted, f"frames/gif {i}", f"{int(off.sum())} of {painted} px differ")
        if off.sum() > .02 * painted:
            sheet(f"frames/gif_{i}", white(a), white(b))


def main():
    global OUT
    folder = Path(sys.argv[1])
    OUT = Path(sys.argv[2]) if len(sys.argv) > 2 else folder / "compared"
    OUT.mkdir(parents=True, exist_ok=True)
    browser = next(b for b in BROWSERS if Path(b).exists())
    cases = [d for d in sorted(folder.iterdir()) if d.is_dir() and d != OUT]
    for d in cases:
        try:
            frames(d) if d.name == "frames" else case(d, browser)
        except Exception as e:  # a file missing or unreadable is a failure of that drawing, not of the comparison
            say(False, d.name, f"{type(e).__name__}: {e}")
    print(f"{len(cases)} drawings, {bad} checks failed")
    return 1 if bad or not cases else 0


if __name__ == "__main__":
    sys.exit(main())
