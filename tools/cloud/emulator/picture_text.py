"""The words in a screenshot with their places, in the shape of a uiautomator dump, so uia.py finds and taps them. For a
screen that never stands still, which uiautomator cannot read. Needs tesseract and Pillow.

  python3 picture_text.py <shot.png> <out.xml>
  python3 picture_text.py --tsv <tesseract.tsv> <out.xml>     the same from words already read (for its test)
"""
import csv
import io
import subprocess
import sys
import tempfile
from xml.sax.saxutils import quoteattr


def pieces(tsv, scale=1.0):
    """Words of one line that stand close together are one piece: two buttons side by side stay two."""
    out, last = [], None
    for r in csv.DictReader(io.StringIO(tsv), delimiter="\t", quoting=csv.QUOTE_NONE):
        word = (r.get("text") or "").strip()
        if not word or float(r["conf"]) < 30:
            continue
        x, y, w, h = (int(r[k]) for k in ("left", "top", "width", "height"))
        line = (r["block_num"], r["par_num"], r["line_num"])
        if last == line and x - out[-1][3] < 1.2 * max(h, out[-1][4] - out[-1][2]):
            p = out[-1]
            out[-1] = [p[0] + " " + word, p[1], min(p[2], y), x + w, max(p[4], y + h)]
        else:
            out.append([word, x, y, x + w, y + h])
        last = line
    return [(t, [round(v / scale) for v in box]) for t, *box in out]


def xml(found):
    rows = ['<node text=%s content-desc="" resource-id="" clickable="false" bounds="[%d,%d][%d,%d]" />'
            % (quoteattr(t), *b) for t, b in found]
    return "<?xml version='1.0' encoding='UTF-8'?>\n<hierarchy from=\"picture\">\n" + "\n".join(rows) + "\n</hierarchy>\n"


def read(png, scale=1.5):
    from PIL import Image, ImageOps
    im = ImageOps.invert(Image.open(png).convert("L"))           # the app is light on dark, tesseract wants it the other way
    im = im.resize((round(im.width * scale), round(im.height * scale)))
    with tempfile.NamedTemporaryFile(suffix=".png") as f:
        im.save(f.name)
        tsv = subprocess.run(["tesseract", f.name, "-", "--psm", "11", "tsv"], capture_output=True, text=True, timeout=40, check=True).stdout
    return pieces(tsv, scale)


if __name__ == "__main__":
    found = pieces(open(sys.argv[2], encoding="utf-8").read()) if sys.argv[1] == "--tsv" else read(sys.argv[1])
    open(sys.argv[-1], "w", encoding="utf-8").write(xml(found))
