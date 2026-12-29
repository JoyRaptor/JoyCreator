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


def patches(im, cell=8, bright=140, most=10):
    """The bright patches on a grey picture, the largest first: a button to choose is one. Boxes in px."""
    from PIL import Image
    w, h = im.width // cell, im.height // cell
    px = im.resize((w, h), Image.BOX, (0, 0, w * cell, h * cell)).tobytes()
    left, out = {i for i in range(w * h) if px[i] > bright}, []
    while left:
        todo, got = [left.pop()], []
        while todo:
            i = todo.pop()
            got.append(i)
            for j in (i - w, i + w, i - 1 if i % w else -1, i + 1 if (i + 1) % w else -1):
                if j in left:
                    left.remove(j)
                    todo.append(j)
        xs, ys = [i % w for i in got], [i // w for i in got]
        box = (min(xs), min(ys), max(xs) + 1, max(ys) + 1)
        # as large as a button at least, and never the whole screen: that one the plain reading reads
        if box[2] - box[0] >= 8 and box[3] - box[1] >= 4 and len(got) < 0.5 * w * h:
            out.append((len(got), [max(0, v * cell - (cell if k < 2 else -cell)) for k, v in enumerate(box)]))
    return [(a, b, min(c, im.width), min(d, im.height)) for _, (a, b, c, d) in sorted(out, reverse=True)[:most]]


def alone(im, box, scale):
    """That patch as a page of its own, dark words on white: what is dark round its slanted ends is made white too."""
    from PIL import Image, ImageDraw, ImageOps
    one = im.crop(box)
    one = ImageOps.autocontrast(one.resize((round(one.width * scale), round(one.height * scale)), Image.LANCZOS))
    edge = Image.new("L", (one.width + 2, one.height + 2), 0)              # a dark rim, so that all of the outside hangs together
    edge.paste(one.point(lambda v: 255 if v > 128 else 0), (1, 1))
    ImageDraw.floodfill(edge, (0, 0), 128)
    outside = edge.crop((1, 1, one.width + 1, one.height + 1)).point(lambda v: 255 if v == 128 else 0)
    one.paste(255, (0, 0), outside)
    # the ground and the rim go white altogether: with a grey field or a thin line round them the words were still a drawing
    return ImageOps.expand(one.point(lambda v: min(255, 2 * v)), 60, 255)


def buttons(im, repo):
    """The words on a question's two buttons, by their shape: the app's own words drawn in the app's own font and laid over
    what stands on the bright button and on the dark one left of it. Tesseract read "Let it in" as "Let" and a lone "No" as
    "-" or not at all (12-29); both are too few letters for it. A shape that is not nearly the same says nothing."""
    from PIL import Image, ImageDraw, ImageFont
    font = ImageFont.truetype(os.path.join(repo, "app/src/main/res/font/plex_sans_variable.ttf"), 28)
    font.set_variation_by_axes([600 if b"eight" in a["name"] else a["default"] for a in font.get_variation_axes()])
    known = []
    for text in sorted({t for q in questions(repo) for t in q[3:]}):
        one = Image.new("L", (400, 80), 0)
        ImageDraw.Draw(one).text((20, 20), text, font=font, fill=255)
        known.append((text, one.crop(one.getbbox())))

    def alike(a, b):
        a, b = a.tobytes(), b.tobytes()
        ma, mb = sum(a) / len(a), sum(b) / len(b)
        both = sum((x - ma) * (y - mb) for x, y in zip(a, b))
        return both / ((sum((x - ma) ** 2 for x in a) * sum((y - mb) ** 2 for y in b)) ** 0.5 or 1)

    def lines(ink):
        """The pieces of writing side by side in a strip where the writing is light on black."""
        strong = ink.point(lambda v: 255 if v > 90 else 0)
        filled, out = [x for x in range(ink.width) if strong.crop((x, 0, x + 1, ink.height)).getbbox()], []
        for x in filled:
            if out and x - out[-1][1] < 20:
                out[-1][1] = x + 1
            else:
                out.append([x, x + 1])
        for x0, x1 in out:
            _, top, _, end = strong.crop((x0, 0, x1, ink.height)).getbbox()
            yield x0, top, x1, end

    found = []
    for box in patches(im):
        bright = alone(im, box, 1)
        bright = bright.crop((60, 60, bright.width - 60, bright.height - 60)).point(lambda v: 255 - v)
        x0 = max(0, box[0] - 260)
        dark = im.crop((x0, box[1], max(x0 + 1, box[0]), box[3])).point(lambda v: max(0, min(255, (v - 70) * 255 // 150)))
        for ink, left in ((bright, box[0]), (dark, x0)):
            for a, b, c, d in lines(ink):
                best = max([(alike(ink.crop((a, b, c, d)).resize(w.size, Image.BILINEAR), w), text) for text, w in known
                            if abs(c - a - w.width) <= 0.12 * w.width + 2 and abs(d - b - w.height) <= 4], default=(0, ""))
                if best[0] > 0.75:
                    found.append((best[1], [left + a, box[1] + b, left + c, box[1] + d]))
    return found


def read(png, repo, scale=1.5, keep=None):
    """The cards are light on dark; the button to choose is dark on bright. On a dark page tesseract takes such a button for
    a drawing and leaves its words out (12-25), so every bright patch is read again as a page of its own. keep: a folder for those pages, to see why one was not read."""
    from PIL import Image, ImageOps
    im = Image.open(png).convert("L")
    big = im.resize((round(im.width * scale), round(im.height * scale)))
    with tempfile.TemporaryDirectory() as d:
        def start(k, one, mode):
            name = os.path.join(d, "%d.png" % k)
            one.save(name)
            return subprocess.Popen(["tesseract", name, "-", "--psm", mode, "tsv"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                    text=True, encoding="utf-8", env={**os.environ, "OMP_THREAD_LIMIT": "1"})
        jobs = [start(0, ImageOps.invert(big), "11"), start(1, big, "11")]
        boxes = patches(im)
        for k, box in enumerate(boxes):
            one = alone(im, box, 2)
            if keep:
                one.save(os.path.join(keep, "patch_%d_%s" % (k, os.path.basename(png))))
            jobs += [start(2 + 2 * k, one, "6"), start(3 + 2 * k, one, "7")]        # as a block of lines, and as one line
        words = [j.communicate(timeout=60)[0] for j in jobs]
    own = []
    for k, (a, b, _, _) in enumerate(boxes):
        got = pieces(words[2 + 2 * k], 2) or pieces(words[3 + 2 * k], 2)
        own += [(t, [p[0] - 30 + a, p[1] - 30 + b, p[2] - 30 + a, p[3] - 30 + b]) for t, p in got]
    return join(join(join(buttons(im, repo), own), pieces(words[0], scale)), pieces(words[1], scale))

def join(first, second):
    """All of the first reading, and from the second only what stands where the first saw nothing."""
    def apart(a, b):
        return a[2] <= b[0] or b[2] <= a[0] or a[3] <= b[1] or b[3] <= a[1]
    return first + [(t, b) for t, b in second if all(apart(b, o) for _, o in first)]


def spaced(found, repo):
    """Tesseract drops a space now and then ("Let itin"). Where every letter is that of one of the app's own texts about
    adding a phone, and in its order, the text gets that one's spaces; any other letter leaves it as it was read."""
    root = ET.parse(os.path.join(repo, "app/src/main/res/values/strings_fleet.xml")).getroot()
    own = {}
    for n in root.iter("string"):
        t = "".join(n.itertext()).replace("\\'", "'")
        if "%" not in t and "\\n" not in t:
            own.setdefault(t.replace(" ", ""), t)
    return [(own.get(t.replace(" ", ""), t), b) for t, b in found]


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
            found = spaced(read(png, repo, keep=folder), repo)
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
    found = pieces(open(sys.argv[2], encoding="utf-8").read()) if sys.argv[1] == "--tsv" else spaced(read(sys.argv[1], "."), ".")
    open(sys.argv[-1], "w", encoding="utf-8").write(xml(found))
