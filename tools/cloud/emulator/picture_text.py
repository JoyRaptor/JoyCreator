"""The words in a screenshot with their places, in the shape of a uiautomator dump, so uia.py finds and taps them. For a
screen that never stands still, which uiautomator cannot read. Needs tesseract and Pillow.

  python3 picture_text.py <shot.png> <out.xml>
  python3 picture_text.py --tsv <tesseract.tsv> <out.xml>     the same from words already read (for its test)
  python3 picture_text.py --self-test <repo> <folder>         draws the two questions of adding a phone, in the app's own
        fonts, colours and words, and reads them back; exit 1 when a number or a button is not read right
  python3 picture_text.py --draw <repo> <folder>              only draws them
"""
import csv
import io
import os
import re
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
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
    """Read twice: the cards are light on dark, but the button to choose is dark on bright."""
    from PIL import Image, ImageOps
    im = Image.open(png).convert("L")
    im = im.resize((round(im.width * scale), round(im.height * scale)))
    with tempfile.TemporaryDirectory() as d:
        jobs = []
        for name, one in (("a.png", ImageOps.invert(im)), ("b.png", im)):
            one.save(os.path.join(d, name))
            jobs.append(subprocess.Popen(["tesseract", os.path.join(d, name), "-", "--psm", "11", "tsv"],
                                         stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, encoding="utf-8",
                                         env={**os.environ, "OMP_THREAD_LIMIT": "1"}))
        first, second = (pieces(j.communicate(timeout=60)[0], scale) for j in jobs)
    return join(first, second)


def join(first, second):
    """All of the first reading, and from the second only what stands where the first saw nothing."""
    def apart(a, b):
        return a[2] <= b[0] or b[2] <= a[0] or a[3] <= b[1] or b[3] <= a[1]
    return first + [(t, b) for t, b in second if all(apart(b, o) for _, o in first)]


def draw(repo, png, title, message, no, yes):
    """A question as the app's pop-up shows it on the emulator (1080 wide, density 315). Returns the buttons' boxes."""
    from PIL import Image, ImageDraw, ImageFont
    fonts = os.path.join(repo, "app/src/main/res/font")
    px = 315 / 160

    def font(name, sp, weight):
        f = ImageFont.truetype(os.path.join(fonts, name), round(sp * px))
        axes = f.get_variation_axes()
        f.set_variation_by_axes([weight if b"eight" in a["name"] else a["default"] for a in axes])
        return f
    body, bold = font("plex_sans_variable.ttf", 14, 400), font("plex_sans_variable.ttf", 14, 600)
    im = Image.new("RGB", (1080, 2220), (5, 5, 7))
    d = ImageDraw.Draw(im)
    d.text((44, 8), "11:53", font=bold, fill=(255, 255, 255))
    d.text((420, 700), "071 139", font=bold, fill=(60, 60, 64))

    def wrapped(text, f, width):
        for para in text.split("\n"):
            line = ""
            for w in para.split(" "):
                if line and d.textlength(line + " " + w, font=f) > width:
                    yield line
                    line = w
                else:
                    line = (line + " " + w).strip()
            yield line
    x0, x1, y = 70, 1010, 800
    head, words = list(wrapped(title, font("archivo_variable.ttf", 18, 800), 700)), list(wrapped(message, body, x1 - x0 - 80))
    bottom = y + 60 + 46 * len(head) + 40 * len(words) + 150
    d.rounded_rectangle((x0, y, x1, bottom), 36, fill=(20, 20, 24))
    for k in range(9):                                                     # the faint drawings in the glass
        d.ellipse((x0 + 100 * k, y + 60 + 23 * k, x0 + 100 * k + 120, y + 180 + 23 * k), outline=(30, 30, 35), width=4)
    y += 40
    for line in head:
        d.text((x0 + 40, y), line, font=font("archivo_variable.ttf", 18, 800), fill=(228, 228, 231))
        y += 46
    y += 14
    for line in words:
        d.text((x0 + 40, y), line, font=body, fill=(161, 161, 170))
        y += 40
    y += 20
    mid, out = (x0 + x1) // 2, []
    for (a, b), text, fill, ink in (((x0 + 40, mid - 6), no, (28, 28, 34), (228, 228, 231)), ((mid + 6, x1 - 40), yes, (53, 246, 191), (5, 5, 7))):
        d.polygon([(a + 20, y), (b, y), (b - 20, y + 76), (a, y + 76)], fill=fill)
        d.text(((a + b) / 2, y + 38), text, font=bold, fill=ink, anchor="mm")
        out.append((a, y, b, y + 76))
    im.save(png)
    return out


def questions(repo):
    """The two questions' words, from the app's own texts: (name, title, message, no, yes)."""
    root = ET.parse(os.path.join(repo, "app/src/main/res/values/strings_fleet.xml")).getroot()
    t = {n.get("name"): "".join(n.itertext()).replace("\\n", "\n").replace("\\'", "'") for n in root.iter("string")}
    phone = "Google sdk_gphone64_x86_"
    return [("base", t["fleet_same_title"], t["fleet_same"].replace("%2$s", phone), t["fleet_ask_no"], t["fleet_same_yes"]),
            ("camera", t["fleet_ask_title"].replace("%1$s", phone), t["fleet_ask"], t["fleet_ask_no"], t["fleet_ask_yes"])]


def self_test(repo, folder, only_draw=False):
    bad = 0
    for number in ("1703", "6895", "4182"):
        for name, title, message, no, yes in questions(repo):
            png = os.path.join(folder, "drawn_%s_%s.png" % (name, number))
            boxes = draw(repo, png, title, message.replace("%1$s", number), no, yes)
            if only_draw:
                continue
            began = time.time()
            found = read(png)
            took = time.time() - began
            seen = [m.group(1) for t, _ in found for m in [re.search(r"shows? (\d{4})(?!\d)", t)] if m]
            wrong = [] if seen and seen[0] == number else ["its number reads %s" % (seen or "nothing")]
            for want, (a, b, c, e) in ((no, boxes[0]), (yes, boxes[1])):
                at = [((p[0] + p[2]) / 2, (p[1] + p[3]) / 2) for t, p in found if t.lower() == want.lower()]
                if not at or not (a < at[0][0] < c and b < at[0][1] < e):
                    wrong.append("its button %s is not found" % want)
            print("drawn %s question %s: %s (%.1f s)" % (name, number, "; ".join(wrong) or "read right", took))
            if wrong:
                print("   words read:", [t for t, _ in found])
            bad += bool(wrong)
    return bad


if __name__ == "__main__":
    if sys.argv[1] in ("--self-test", "--draw"):
        sys.exit(1 if self_test(sys.argv[2], sys.argv[3], sys.argv[1] == "--draw") else 0)
    found = pieces(open(sys.argv[2], encoding="utf-8").read()) if sys.argv[1] == "--tsv" else read(sys.argv[1])
    open(sys.argv[-1], "w", encoding="utf-8").write(xml(found))
