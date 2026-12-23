"""Does each exported SVG look like the PNG of the same drawing?  python -B tools/svg_matches_png.py <folder> [out folder]

Every NAME.svg with a NAME.png beside it (jb_words_bench.sh leaves them in exports/) is drawn by headless Edge or Chrome and
compared pixel by pixel. An outline's edge is smoothed a little differently by every renderer, so a pixel counts as wrong
only when nothing like it is within one pixel. Side-by-side pictures of what differs go to the out folder.
Needs Pillow and numpy.
"""
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image

Image.MAX_IMAGE_PIXELS = None
BROWSERS = [r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe", r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
            r"C:\Program Files\Google\Chrome\Application\chrome.exe", "/usr/bin/google-chrome", "/usr/bin/chromium"]
NEAR = 40      # out of 255: seen as another colour
ALLOWED = 0.002  # of the painted pixels


def draw(browser, svg, size, out):
    page = out.with_suffix(".html")
    page.write_text(f'<!doctype html><style>*{{margin:0}}img{{display:block}}</style><img src="{svg.resolve().as_uri()}" width="{size[0]}" height="{size[1]}">',
                    encoding="utf-8")
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        subprocess.run([browser, "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1", f"--user-data-dir={profile}",
                        "--allow-file-access-from-files", "--default-background-color=00000000", f"--window-size={size[0]},{size[1]}",
                        f"--screenshot={out.resolve()}", page.resolve().as_uri()], check=True, capture_output=True, timeout=120)
    page.unlink()
    return Image.open(out).convert("RGBA")


def premultiplied(im):
    a = np.asarray(im, dtype=np.float32)
    return np.concatenate([a[..., :3] * a[..., 3:] / 255, a[..., 3:]], axis=2)


def wrong(a, b):
    """Pixels of a with nothing like them in b within one pixel."""
    best = np.full(a.shape[:2], 1e9, dtype=np.float32)
    p = np.pad(b, ((1, 1), (1, 1), (0, 0)), mode="edge")
    low = np.full(b.shape, 1e9, dtype=np.float32)
    high = np.full(b.shape, -1e9, dtype=np.float32)
    for dy in range(3):
        for dx in range(3):
            q = p[dy:dy + b.shape[0], dx:dx + b.shape[1]]
            low = np.minimum(low, q)
            high = np.maximum(high, q)
    best = np.maximum(np.maximum(low - a, a - high), 0).max(axis=2)
    return best > NEAR


def main():
    folder = Path(sys.argv[1])
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else folder / "compared"
    out.mkdir(parents=True, exist_ok=True)
    browser = next(b for b in BROWSERS if Path(b).exists())
    bad = 0
    pairs = [s for s in sorted(folder.glob("*.svg")) if s.with_suffix(".png").exists()]
    for svg in pairs:
        png = Image.open(svg.with_suffix(".png")).convert("RGBA")
        drawn = draw(browser, svg, png.size, out / (svg.stem + "_svg.png"))
        if drawn.size != png.size:
            print(f"FAIL {svg.stem}: the SVG draws {drawn.size}, the PNG is {png.size}")
            bad += 1
            continue
        a, b = premultiplied(png), premultiplied(drawn)
        off = wrong(a, b) | wrong(b, a)
        painted = max(1, int((a[..., 3] > 0).sum()))
        share = off.sum() / painted
        ok = share <= ALLOWED
        bad += not ok
        text = svg.read_text(encoding="utf-8")
        print(f"{'ok  ' if ok else 'FAIL'} {svg.stem}: {int(off.sum())} of {painted} painted px differ ({share:.3%}); {png.size[0]}x{png.size[1]}, "
              f"{text.count('<path')} outlines, {text.count('<image')} pictures, {len(text) // 1024} KB")
        if not ok:
            sheet = Image.new("RGB", (png.width * 3, png.height), "white")
            sheet.paste(png, (0, 0), png)
            sheet.paste(drawn, (png.width, 0), drawn)
            sheet.paste(Image.fromarray((off * 255).astype(np.uint8)), (png.width * 2, 0))
            sheet.save(out / (svg.stem + "_differs.png"))
    print(f"{len(pairs)} compared, {bad} differ")
    return 1 if bad or not pairs else 0


if __name__ == "__main__":
    sys.exit(main())
