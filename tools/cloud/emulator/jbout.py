"""JoyBrush seen from the outside: drives the real app on the emulator the way a person would, by its labels.

  python3 jbout.py <walk>      walks: see WALKS at the bottom. Needs adb, $OUT, $PKG.

Every step() takes a picture, reads the screen's controls and checks four things: JoyBrush is still in front, nothing
crashed or froze, and no control is unlabelled, off the screen, under another control or too small for a finger.
Results go to $OUT/result.txt (PASS / FAIL / LOOK / INFO), the control list of each step to ui_<step>.txt.
"""
import json
import os
import random
import re
import struct
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
import zlib

OUT, PKG = os.environ["OUT"], os.environ["PKG"]
JB = PKG + "/cc.joycreator.joybrush.android.JoyBrushActivity"
NEW = PKG + "/cc.joycreator.joybrush.android.picture.NewDrawingActivity"
FILES = "/sdcard/Android/data/%s/files" % PKG
DENSITY = 315 / 160.0
counts = {"PASS": 0, "FAIL": 0, "LOOK": 0, "INFO": 0}
shots = 0
seen_faults = set()


def adb(*a, timeout=60, raw=False):
    try:
        r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if raw else ""
    return r.stdout if raw else (r.stdout + r.stderr).decode("utf-8", "replace").replace("\r", "")


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


def say(kind, words):
    counts[kind] += 1
    line = "%s %s" % (kind, words)
    print(line, flush=True)
    with open(OUT + "/result.txt", "a", encoding="utf-8") as f:
        f.write(line + "\n")


def check(ok, words):
    say("PASS" if ok else "FAIL", words)
    return ok


def shot(name):
    global shots
    shots += 1
    p = "%s/%03d_%s.png" % (OUT, shots, re.sub(r"[^A-Za-z0-9]+", "_", name)[:50])
    data = adb("exec-out", "screencap", "-p", raw=True)
    if not data:
        say("FAIL", "the emulator stopped answering at '%s'" % name)
        finish()
    open(p, "wb").write(data)
    return p


def pixels():
    """The screen as (w, h, bytes RGBA)."""
    for _ in range(5):                  # just after a wake or a restart the grab can come back empty
        d = adb("exec-out", "screencap", raw=True)
        if len(d) > 12:
            break
        time.sleep(3)
    w, h, _ = struct.unpack("<III", d[:12])
    return w, h, d[len(d) - w * h * 4:]


def changed(a, b, box=None, step=4, than=60):
    """Share of the pixels in box (x0,y0,x1,y1) that differ between two pixels() pictures."""
    w, h, pa = a
    w2, h2, pb = b
    if (w, h) != (w2, h2):
        return 1.0
    x0, y0, x1, y1 = box or page_box(w, h)
    n = c = 0
    for y in range(y0, y1, step):
        for x in range(x0, x1, step):
            o = (y * w + x) * 4
            n += 1
            if abs(pa[o] - pb[o]) + abs(pa[o + 1] - pb[o + 1]) + abs(pa[o + 2] - pb[o + 2]) > than:
                c += 1
    return c / max(1, n)


def page_box(w, h):
    """The middle of the page: clear of the strip, the layer column, the top bar and the tilt pad."""
    return (int(w * .15), int(h * .22), int(w * .85), int(h * .80)) if h > w else (int(w * .15), int(h * .25), int(w * .80), int(h * .75))


# Android's two made-up languages (access.py lang=): en-XA writes [Šåṽé one] for Save, ar-XB hides direction marks in the words.
_XA = str.maketrans("åƀçðéƒĝĥîĵķļḿñöþʠŕšţûṽŵẋýžÅƁÇÐÉƑĜĤÎĴĶĻḾÑÖÞǪŔŠŢÛṼŴẊÝŽ¡¿€",
                    "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ!?$", "\u200e\u200f\u202a\u202b\u202c\u202d\u202e")
_NUMBERS = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split()


def plain(t):
    """The English behind a word in a made-up language, so that a walk finds its buttons."""
    t = t.translate(_XA)
    if t.startswith("[") and t.endswith("]"):
        w = t[1:-1].split(" ")
        while len(w) > 1 and w[-1] in _NUMBERS:
            w.pop()
        t = " ".join(w)
    return t


class Node:
    def __init__(self, n, parents):
        g = n.get
        self.text, self.desc = plain(g("text") or ""), plain(g("content-desc") or "")
        self.rid = (g("resource-id") or "").split("/")[-1]
        self.click, self.long = g("clickable") == "true", g("long-clickable") == "true"
        self.cls, self.on, self.pkg = (g("class") or "").split(".")[-1], g("enabled") == "true", g("package") or ""
        self.b = tuple(map(int, re.findall(r"-?\d+", g("bounds") or "0 0 0 0")))
        self.parents, self.kids = parents, []

    @property
    def cx(self): return (self.b[0] + self.b[2]) // 2

    @property
    def cy(self): return (self.b[1] + self.b[3]) // 2

    def words(self):
        if self.text or self.desc:
            return (self.text + " | " + self.desc).strip(" |")
        for k in self.kids:
            w = k.words()
            if w:
                return w
        return ""


def ui(tries=3):
    """The controls on the screen; [] when the screen could not be read."""
    for _ in range(tries):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1", 40)
        x = adb("exec-out", "cat", "/sdcard/ui.xml", raw=True)
        try:
            root = ET.fromstring(x)
        except ET.ParseError:
            time.sleep(1)
            continue
        out = []

        def walk(e, parents):
            for c in e.findall("node"):
                n = Node(c, parents)
                if parents:
                    parents[-1].kids.append(n)
                out.append(n)
                walk(c, parents + [n])
        walk(root, [])
        if out:
            return out
    return []


def find(needle, nodes=None, exact=False):
    nodes = nodes if nodes is not None else ui()
    k = needle.lower()
    hit = [n for n in nodes if (k in (n.text.lower(), n.desc.lower()) if exact else k in n.text.lower() or k in n.desc.lower())]
    return hit[0] if hit else None


def tap_xy(x, y): sh("input tap %d %d" % (x, y))
def swipe(x0, y0, x1, y1, ms=400): sh("input swipe %d %d %d %d %d" % (x0, y0, x1, y1, ms))
def key(k): sh("input keyevent " + k)


def back():
    key("KEYCODE_BACK")
    time.sleep(1.2)


def tap(needle, nodes=None, exact=False, wait=1.5):
    n = find(needle, nodes, exact)
    if not n:
        return False
    tap_xy(n.cx, n.cy)
    time.sleep(wait)
    return True


def hold(needle, nodes=None, ms=1100):
    n = find(needle, nodes)
    if not n:
        return False
    swipe(n.cx, n.cy, n.cx, n.cy, ms)
    time.sleep(1.5)
    return True


def front():
    m = re.search(r"(?:mResumedActivity|topResumedActivity)[^\n]*?\s([\w.]+/[\w.$]+)", sh("dumpsys activity activities"))
    return m.group(1) if m else ""


def in_jb(): return "JoyBrushActivity" in front()


def crashes(where):
    """New crashes and freezes since the last look."""
    log = sh("logcat -d -v brief -s AndroidRuntime:E ActivityManager:E DEBUG:F", 60)
    bad = False
    for m in re.finditer(r"FATAL EXCEPTION: (.+?)\n((?:.*\n){1,14})", log):
        if PKG not in m.group(2):
            continue
        sig = "crash " + re.sub(r"\(\s*\d+\)", "", " / ".join(x.split("):", 1)[-1].strip() for x in m.group(2).split("\n")[1:6]))[:600]
        if sig not in seen_faults:
            seen_faults.add(sig)
            say("FAIL", "[%s] %s" % (where, sig))
            bad = True
    for m in re.finditer(r"ANR in (%s\S*).*" % re.escape(PKG), log):
        if m.group(0) not in seen_faults:
            seen_faults.add(m.group(0))
            say("FAIL", "[%s] froze: %s" % (where, m.group(0)))
            bad = True
    return bad


def audit(where, nodes, w, h):
    """Unlabelled, clipped, overlapping and small controls. Each fault is said once."""
    mine = [n for n in nodes if n.pkg == PKG and (n.click or n.long) and n.on]

    def fault(kind, n, more=""):
        name = n.words()[:60] or "%s at %s" % (n.cls, n.b)
        k = (kind, name if n.words() else n.b, more[:30])
        if k in seen_faults:
            return
        seen_faults.add(k)
        say("LOOK", "[%s] %s: %s %s%s" % (where, kind, name, n.b, " " + more if more else ""))
    for n in mine:
        x0, y0, x1, y1 = n.b
        bw, bh = x1 - x0, y1 - y0
        if bw <= 0 or bh <= 0:
            continue
        if bw >= w * .95 and bh >= h * .8:      # the page itself, a scrim
            continue
        if not n.words():
            fault("no label", n)
        scrolls = any("Scroll" in p.cls or "Recycler" in p.cls or "List" in p.cls for p in n.parents)
        if (x0 < 0 or y0 < 0 or x1 > w or y1 > h):
            fault("off the screen", n)
        if min(bw, bh) < 24 * DENSITY and not scrolls:
            fault("small", n, "%d x %d dp" % (bw / DENSITY, bh / DENSITY))
    for i, a in enumerate(mine):
        for b in mine[i + 1:]:
            if a in b.parents or b in a.parents or not a.words() or not b.words():
                continue
            ox = min(a.b[2], b.b[2]) - max(a.b[0], b.b[0])
            oy = min(a.b[3], b.b[3]) - max(a.b[1], b.b[1])
            if ox <= 4 or oy <= 4:
                continue
            small = min((n.b[2] - n.b[0]) * (n.b[3] - n.b[1]) for n in (a, b))
            if small and ox * oy > .25 * small and max((n.b[2] - n.b[0]) * (n.b[3] - n.b[1]) for n in (a, b)) < w * h * .4:
                fault("overlap", a, "with " + b.words()[:50])


def step(name, look=False, expect_jb=True):
    p = shot(name)
    nodes = ui()
    m = re.findall(rb"IHDR(.{8})", open(p, "rb").read(64), re.S)
    w, h = struct.unpack(">II", m[0]) if m else (1080, 2220)
    with open("%s/ui_%03d.txt" % (OUT, shots), "w", encoding="utf-8") as f:
        f.write(name + "\n")
        for n in nodes:
            if n.text or n.desc or n.click:
                f.write("%s%s %s | %s | %s\n" % ("c" if n.click else "-", "L" if n.long else "-", n.b, n.text[:120], n.desc[:160]))
    crashes(name)
    if expect_jb and not in_jb():
        say("FAIL", "[%s] JoyBrush is not in front: %s" % (name, front()))
    audit(name, nodes, w, h)
    if look:
        say("LOOK", "%s (%s)" % (name, os.path.basename(p)))
    return nodes


def finish():
    say("INFO", "done: %(PASS)d pass, %(FAIL)d fail, %(LOOK)d to look at" % counts)
    open(OUT + "/log_joybrush.txt", "w", encoding="utf-8").write(
        "\n".join(x for x in sh("logcat -d -v time", 90).split("\n") if "JoyBrush" in x or "AndroidRuntime" in x or "ANR" in x))
    sys.exit(1 if counts["FAIL"] else 0)


# ---- helpers in JoyBrush's own words

def wait_page(limit=60):
    """Until the drawing's page is up and its strip can be read."""
    end = time.time() + limit
    while time.time() < end:
        n = ui(1)
        if find("tap again for the brushes", n):
            return n
        for w in ("Got it", "Not now", "Skip", "Continue"):
            if find(w, n, True):
                tap(w, n, True)
        time.sleep(1)
    return []


def new_drawing(extra=""):
    sh("am force-stop " + PKG)
    time.sleep(1)
    sh("logcat -c")
    sh("am start -n %s %s" % (NEW, extra))
    time.sleep(6)
    if not check(bool(wait_page()), "a new drawing opens (%s)" % (extra or "screen size")):
        shot("no_page")
        finish()
    time.sleep(2)
    # A walk before this one may have left the eraser in hand. A tap takes the brush; if it was in hand already, the drawer opens.
    if tap("tap again for the brushes"):
        time.sleep(1)
        if find("Hold for its settings.", ui()):
            back()
        check(in_jb(), "the brush is in hand and JoyBrush in front")


def reopen(kill=True):
    if kill:
        sh("am force-stop " + PKG)
        time.sleep(1)
    sh("am start -n " + JB)
    time.sleep(6)
    ok = bool(wait_page())
    if side_now and size() != size_now:
        turn(side_now)
    time.sleep(3)
    return ok


def comeback():
    """Back to JoyBrush the way a person comes: the recent apps, then the card in the middle (the same screen, not a new one)."""
    key("KEYCODE_APP_SWITCH")
    time.sleep(3)
    w, h = size_now
    shot("recents")
    card = [n for n in ui() if re.search("joy creator|fadcam", (n.text + n.desc).lower())]
    if card:
        tap_xy(card[0].cx, card[0].cy)
    else:
        tap_xy(w // 2, h // 2)
    time.sleep(3)
    ok = in_jb()
    if not ok:
        say("INFO", "the recent apps did not bring JoyBrush back (front: %s, card found: %s)" % (front(), bool(card)))
    return ok and bool(wait_page())


def size():
    w, h, _ = pixels()
    return w, h


def stroke(fx0, fy0, fx1, fy1, ms=350):
    """A finger stroke, in fractions of the page's middle."""
    w, h = size_now
    x0, y0, x1, y1 = page_box(w, h)
    swipe(x0 + (x1 - x0) * fx0, y0 + (y1 - y0) * fy0, x0 + (x1 - x0) * fx1, y0 + (y1 - y0) * fy1, ms)


size_now = (1080, 2220)
side_now = 0


def ink_from(fn, wait=1.5):
    """Runs fn and answers what share of the page changed."""
    a = pixels()
    fn()
    time.sleep(wait)
    return changed(a, pixels())


def turn(side):
    global size_now, side_now
    side_now = side
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation %d" % side)
    time.sleep(4)
    size_now = size()


def ask_ink():
    """Ink in hand, so a stroke shows."""
    tap("tap again for the brushes")


def note_words(nodes=None):
    """Words in a banner: read from the dump, which can miss a short one; the picture is the proof."""
    return " / ".join(n.text for n in (nodes or ui()) if n.text and len(n.text) > 14)[:300]


def open_layers(nodes=None):
    """The layer column is shut on a new drawing: the top bar's Layers button opens it."""
    nodes = nodes or ui()
    if find("Add a layer above", nodes):
        return nodes
    n = find("Layers", nodes, True)
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(1.5)
    return ui()


def layer_menu(nodes=None):
    """The first layer's options: a tap picks it, a second opens them."""
    nodes = open_layers(nodes)
    if not tap("tap to paint on it", nodes):
        return []
    n = ui()
    if not find("Delete layer", n) and not find("Make a copy of this layer", n):     # a short screen has Delete below the fold
        tap("tap to paint on it", n)
        n = ui()
    if not find("Delete layer", n) and not find("Make a copy of this layer", n):
        tap("tap again for its options", n)
        n = ui()
    return n


def menu_row(words, nodes=None):
    """Taps a row of the open menu, scrolling the menu to reach it."""
    nodes = nodes or ui()
    for _ in range(5):
        n = find(words, nodes, True)
        if n:
            tap_xy(n.cx, n.cy)
            time.sleep(1.5)
            return True
        rows = [x for p in nodes for x in [p] if "Scroll" in p.cls and p.b[3] - p.b[1] > 300]
        if not rows:
            return False
        b = rows[-1].b
        swipe((b[0] + b[2]) // 2, b[3] - 60, (b[0] + b[2]) // 2, b[1] + 60, 400)
        time.sleep(1)
        nodes = ui()
    return False


def png(path, w, h, colour):
    """An opaque PNG written a row at a time; colour(x, y) or a fixed (r, g, b)."""
    c = zlib.compressobj(1)
    body = b""
    for y in range(h):
        if callable(colour):
            row = b"".join(bytes(colour(x, y)) for x in range(w))
        else:
            row = bytes(colour) * w
        body += c.compress(b"\x00" + row)
    body += c.flush()

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
                           + chunk(b"IDAT", body) + chunk(b"IEND", b""))


def bands(path, w, h, n=8):
    """A big photo stand-in: coloured bands, cheap to make at any size."""
    c = zlib.compressobj(1)
    body = b""
    cols = [(220, 60, 40), (240, 170, 40), (60, 160, 70), (40, 90, 200), (130, 60, 170), (30, 30, 30), (240, 240, 230), (90, 200, 210)]
    seg = w // n
    rows = [b"\x00" + b"".join(bytes(cols[(k + r) % 8]) * (seg if k < n - 1 else w - seg * (n - 1)) for k in range(n)) for r in range(8)]
    for y in range(h):
        body += c.compress(rows[y * 8 // h])
    body += c.flush()

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
                           + chunk(b"IDAT", body) + chunk(b"IEND", b""))


def push(local, name):
    sh("mkdir -p " + FILES)
    adb("push", local, FILES + "/" + name, timeout=120)


# ---- walks

DOORS = [
    ("Tools", ["tap:boards, rulers and guides"]), ("Pin", ["tap:Pin a reference"]), ("Pin options", ["hold:Pin a reference"]),
    ("Layers off and on", ["tap:=Layers", "tap:=Layers"]), ("Joybot", ["tap:ask it to add layers"]),
    ("Brush drawer", ["tap:tap again for the brushes", "tap:tap again for the brushes"]), ("Brush settings", ["hold:tap again for the brushes"]),
    ("Smudge drawer", ["tap:tap again for the smudge", "tap:tap again for the smudge"]), ("Smudge settings", ["hold:tap again for the smudge"]),
    ("Eraser drawer", ["tap:tap again for the erasers", "tap:tap again for the erasers"]), ("Eraser settings", ["hold:tap again for the erasers"]),
    ("Select settings", ["tap:tap a line to pick it", "tap:tap a line to pick it"]), ("Bucket settings", ["hold:Paint bucket"]),
    ("Text", ["tap:type words in a font"]), ("Clone settings", ["hold:Clone and heal"]), ("Size slider", ["tap:drag up or down, or tap for a slider"]),
    ("Colour", ["tap:tap to pick, or drag"]), ("Opacity slider", ["tap:=Opacity"]), ("Paper", ["layers:", "tap:tap to change"]),
    ("Layer options", ["layers:", "tap:tap to paint on it", "tap:tap to paint on it"]),
]


def do(act):
    how, words = act.split(":", 1)
    if how == "layers":
        return bool(find("Add a layer above", open_layers()))
    if words in ("=Layers",):
        n = find("Layers", None, True)
        if n:
            tap_xy(n.cx, n.cy)
            time.sleep(1.5)
        return bool(n)
    if words == "=Opacity":
        hits = [n for n in ui() if n.desc.startswith("Opacity")]
        if hits:
            tap_xy(hits[0].cx, hits[0].cy)
            time.sleep(1.5)
        return bool(hits)
    return hold(words) if how == "hold" else tap(words)


def crawl_doors(tag):
    u = find("Undo (or tap")
    undo_at = u.b if u else None
    for name, acts in DOORS:
        got = all([do(a) for a in acts])
        if not got:
            say("FAIL", "[%s] %s: its button was not found" % (tag, name))
            shot("%s_%s_missing" % (tag, name))
        step("%s %s" % (tag, name))
        back()
        if not in_jb():
            # some doors only change a tool: Back then leaves, which is right with nothing open
            say("INFO", "[%s] %s then Back left JoyBrush (front: %s)" % (tag, name, front()))
            reopen(False)
            continue
        after = ui()
        u = find("Undo (or tap", after)
        if u and undo_at and u.b != undo_at:       # JBO-2: Android's bars stayed and pushed the controls down
            say("FAIL", "[%s] %s then Back moved the top bar: Undo at %s, was %s" % (tag, name, u.b, undo_at))
            shot("%s_%s_moved" % (tag, name))
            undo_at = u.b
        if not find("tap again for the brushes", after):
            say("FAIL", "[%s] %s: after one Back the strip is not back" % (tag, name))
            step("%s %s after back" % (tag, name))
            back()
            if not in_jb():
                reopen(False)


def decode_png(data):
    """(w, h, channels, bytes) of an 8-bit RGB or RGBA PNG."""
    pos, body, head = 8, b"", None
    while pos < len(data):
        n = struct.unpack(">I", data[pos:pos + 4])[0]
        t, d = data[pos + 4:pos + 8], data[pos + 8:pos + 8 + n]
        if t == b"IHDR":
            head = struct.unpack(">IIBBBBB", d)
        if t == b"IDAT":
            body += d
        pos += n + 12
    w, h, depth, kind = head[0], head[1], head[2], head[3]
    assert depth == 8 and kind in (2, 6), head
    ch, raw = 4 if kind == 6 else 3, zlib.decompress(body)
    line, prev, out, at = w * ch, bytearray(w * ch), bytearray(), 0
    for _ in range(h):
        f, row = raw[at], bytearray(raw[at + 1:at + 1 + line])
        at += line + 1
        for i in range(line):
            a = row[i - ch] if i >= ch else 0
            b, c = prev[i], (prev[i - ch] if i >= ch else 0)
            if f == 1:
                row[i] = (row[i] + a) & 255
            elif f == 2:
                row[i] = (row[i] + b) & 255
            elif f == 3:
                row[i] = (row[i] + (a + b) // 2) & 255
            elif f == 4:
                q = a + b - c
                pa, pb, pc = abs(q - a), abs(q - b), abs(q - c)
                row[i] = (row[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        out += row
        prev = row
    return w, h, ch, bytes(out)


def recents():
    """The app's recent colours, newest first, as rrggbb."""
    x = sh("run-as %s cat shared_prefs/faditor_color_picker.xml" % PKG)
    m = re.search(r'name="recents">([^<]*)<', x)
    return [("%08x" % int(v, 16))[2:] for v in m.group(1).split(",") if v] if m else []


def walk_colour():
    """The colour picked is the colour painted, picked back up and exported, to the number: dark, light and middling."""
    global size_now
    size_now = size()       # strokes and pixel reads must speak of the same screen
    dens = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160.0    # this emulator's own, not the usual one
    for want in ("123456", "050403", "fafbfc"):
        sh("am force-stop " + PKG)
        other = "ff00c000"
        open("/tmp/colour.xml", "w").write('<map><string name="recents">ff%s,%s</string></map>' % (want, other))
        adb("push", "/tmp/colour.xml", "/data/local/tmp/colour.xml")
        sh("run-as %s mkdir -p shared_prefs; run-as %s cp /data/local/tmp/colour.xml shared_prefs/faditor_color_picker.xml" % (PKG, PKG))
        if not check(recents()[:1] == [want], "[%s] the recent colour is in place (%s)" % (want, recents())):
            continue
        sh("touch /sdcard/jbo_mark")
        new_drawing()
        check(pick_brush("Ink"), "[%s] the ink pen is found" % want)
        newest = find("1 of 2", ui())
        if not check(bool(newest) and "recent colour" in newest.desc, "[%s] the recent-colour bar is there" % want):
            step("no bar " + want)
            continue
        tap_xy(newest.cx, newest.cy)
        time.sleep(1.5)
        stroke(.15, .5, .85, .5, 900)
        time.sleep(3)
        w, h, px = pixels()
        bx0, by0, bx1, by1 = page_box(w, h)
        x, y = (bx0 + bx1) // 2, (by0 + by1) // 2
        o = (y * w + x) * 4
        seen = "%02x%02x%02x" % (px[o], px[o + 1], px[o + 2])
        step("painted " + want, look=True)
        check(seen == want, "[%s] the stroke on the screen is %s" % (want, seen))
        # the finger eyedropper, dragged off the swatch: it samples above the fingertip
        sw = find("tap to pick, or drag", ui())
        if check(bool(sw), "[%s] the colour swatch is there" % want):
            # Moved there and lifted there, event by event: the app samples the last move, and `input swipe` may stop short of
            # its end. A real finger samples above its tip, this emulator's may count as no finger and sample under it.
            def drag(tx, ty):
                sw = find("tap to pick, or drag", ui())
                sh("input motionevent DOWN %d %d" % (sw.cx, sw.cy))
                for _ in range(3):
                    sh("input motionevent MOVE %d %d" % (tx, ty))
                    time.sleep(.5)
                sh("input motionevent UP %d %d" % (tx, ty))
                time.sleep(2)
            drag(x, y)
            if recents()[:1] != [want]:
                drag(x, y + int(76 * dens))
            check(recents()[:1] == [want], "[%s] the eyedropper takes it back as %s" % (want, recents()[:1]))
        # "Send to Studio" writes the board's picture into the app's own folder: the same exporter, with no system picker.
        menu_row("Export…", files_menu())
        time.sleep(3)
        check(menu_row("Choose a format  ›"), "[%s] the export menu leads to the sheet" % want)
        time.sleep(3)
        check(tap("Send to Studio", ui(), True, 3), "[%s] the export sheet offers Send to Studio" % want)
        buttons = [x for x in ui() if x.desc.startswith("Export Board")]
        if buttons:
            tap_xy(max(buttons, key=lambda x: x.cy).cx, max(buttons, key=lambda x: x.cy).cy)
        time.sleep(15)
        step("sent " + want, expect_jb=False)
        new = [f for f in sh("run-as %s sh -c 'find . -name \\*.png -newer shared_prefs/faditor_color_picker.xml' 2>/dev/null" % PKG).split("\n") if f.startswith("./") and "thumb" not in f.lower()]
        say("INFO", "[%s] pictures written: %s" % (want, new[:6]))
        if not check(bool(new), "[%s] a PNG was written" % want):
            continue
        got = adb("exec-out", "run-as", PKG, "cat", new[-1], raw=True)
        open("%s/export_%s.png" % (OUT, want), "wb").write(got)
        ew, eh, ch, body = decode_png(open("%s/export_%s.png" % (OUT, want), "rb").read())
        count = {}
        for o in range(0, len(body), ch * 7):
            c = "%02x%02x%02x" % (body[o], body[o + 1], body[o + 2])
            count[c] = count.get(c, 0) + 1
        top = sorted(count.items(), key=lambda kv: -kv[1])[:4]
        check(count.get(want, 0) > 200, "[%s] the exported picture holds it exactly (%d of the sampled pixels; most common %s)" % (want, count.get(want, 0), top))


def seed_recents(*colours):
    """Puts the app's recent colours (rrggbb, newest first) in place; the app must be stopped."""
    open("/tmp/colour.xml", "w").write('<map><string name="recents">%s</string></map>' % ",".join("ff" + c for c in colours))
    adb("push", "/tmp/colour.xml", "/data/local/tmp/colour.xml")
    sh("run-as %s mkdir -p shared_prefs; run-as %s cp /data/local/tmp/colour.xml shared_prefs/faditor_color_picker.xml" % (PKG, PKG))


def eyedrop_at(x, y, dens, what):
    """The finger eyedropper from the swatch to (x, y): what it takes must be what the screen shows there."""
    w, h, px = pixels()
    o = (y * w + x) * 4
    shown = "%02x%02x%02x" % (px[o], px[o + 1], px[o + 2])

    def drag(tx, ty):
        sw = find("tap to pick, or drag", ui())
        sh("input motionevent DOWN %d %d" % (sw.cx, sw.cy))
        for _ in range(3):
            sh("input motionevent MOVE %d %d" % (tx, ty))
            time.sleep(.5)
        sh("input motionevent UP %d %d" % (tx, ty))
        time.sleep(2)
    drag(x, y)
    if recents()[:1] != [shown]:        # a finger samples above its tip
        drag(x, y + int(76 * dens))
    check(recents()[:1] == [shown], "[%s] the eyedropper takes what is shown, %s (took %s)" % (what, shown, recents()[:1]))


def chips(name):
    return [n for n in ui() if n.desc.startswith("Use this colour from %s" % name)]


def walk_palette():
    """A colour set made, added to, thinned, renamed, deleted, sent in by Share; picking from a photo and through layers."""
    global size_now
    size_now = size()
    w, h = size_now
    dens = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160.0

    def panel():
        tap("tap to pick, or drag", wait=3)

    def heading():
        n = find(": rename or delete this set", ui())   # (the emulator's keyboard may double a letter of a name)
        if n:
            tap_xy(n.cx, n.cy)
            time.sleep(2)
        return bool(n)

    sh("am force-stop " + PKG)
    seed_recents("123456", "c04000")
    new_drawing()
    tap("1 of 2")
    panel()
    check(menu_tap("Make a colour set"), "a new set can be made")
    say("INFO", "words after making it: " + note_words())
    check(len(chips("My colours")) == 1, "it holds the colour in hand (%d chips)" % len(chips("My colours")))
    step("set made", look=True)
    back()
    tap("2 of ")
    panel()
    check(menu_tap("Add the colour in hand"), "the set ends in a +")
    check(len(chips("My colours")) == 2, "the + adds a colour (%d chips)" % len(chips("My colours")))
    step("colour added", look=True)
    c = chips("My colours")
    if c:
        swipe(c[0].cx, c[0].cy, c[0].cx, c[0].cy, 900)
    n = ui()                                             # the banner does not wait: its Undo is taken from the same look
    undone = tap("Undo", n, True, 3)
    left = len([x_ for x_ in n if x_.desc.startswith("Use this colour from My colours")])
    check(left == 1, "a held chip is taken out (%d chips)" % left)
    check(undone, "and offers Undo")
    if not find("Make a colour set", ui()):
        panel()
    check(len(chips("My colours")) == 2, "Undo puts it back (%d chips)" % len(chips("My colours")))
    check(heading(), "the set's name opens its choices")
    step("set choices", look=True)
    check(tap("Rename", None, True), "Rename is there")
    sh("input text Dusk")
    time.sleep(1)
    step("rename", look=True)
    tap("Rename", None, True, 3)
    if not find("Make a colour set", ui()):
        panel()
    check(len(chips("Du")) == 2, "renamed to Dusk with both colours (%d)" % len(chips("Du")))
    step("renamed", look=True)
    heading()
    check(tap("Delete set", None, True, 1), "Delete set is there")
    n = ui()
    undone = tap("Undo", n, True, 3)
    check(not [x_ for x_ in n if x_.desc.startswith("Use this colour from Du")], "the set is gone")
    check(undone, "and offers Undo")
    if not find("Make a colour set", ui()):
        panel()
    check(len(chips("Du")) == 2, "Undo brings the set back (%d)" % len(chips("Du")))
    step("set back", look=True)
    back()

    # brought in by Share
    open("/tmp/Sunset.palette.json", "w").write('{"name":"Sunset","colours":["#FF7A00","#C2185B","#4A148C"]}')
    push("/tmp/Sunset.palette.json", "Sunset.palette.json")
    # from a public place, as another app's file would be (the app's own folder is refused from outside: OutsideDoor)
    sh("cp %s/Sunset.palette.json /sdcard/Download/Sunset.palette.json" % FILES)
    sh("am start -n %s/com.fadcam.joyfolder.studio.ShareInActivity -a android.intent.action.SEND -t application/json "
       "--eu android.intent.extra.STREAM file:///sdcard/Download/Sunset.palette.json" % PKG)
    time.sleep(6)
    n = step("shared set arrives", look=True, expect_jb=False)
    check(bool(find("colour set", n)), "a shared set is taken in and said to be a colour set")
    tap("Done", n, True)
    reopen()
    panel()
    check(len(chips("Sunset")) == 3, "the shared set is under the wheel (%d chips)" % len(chips("Sunset")))
    step("both sets", look=True)
    back()

    # picking what is shown
    bands("/tmp/photo.png", 1200, 1600)
    push("/tmp/photo.png", "photo.png")
    new_drawing("--es jb_test_picture photo.png")
    step("photo", look=True)
    x, y = int(w * .5), int(h * .5)
    eyedrop_at(x, y, dens, "photo")
    seed = "ff3020"
    sh("am force-stop " + PKG)
    seed_recents(seed, "00c000")
    check(reopen(False), "the photo drawing comes back")
    tap("1 of 2")
    check(tap("Add a layer above", open_layers()), "a layer above the photo")
    tap("Layers", None, True)                       # the column does not take Back: that would leave the drawing
    pick_brush("Ink")
    swipe(int(w * .25), y, int(w * .85), y, 900)
    time.sleep(3)

    def options():                                       # of the layer in hand, the one just painted
        open_layers()
        return menu_tap("tap again for its options")
    check(options(), "the layer's options open")
    check(menu_tap("Layer opacity", 1.5), "the layer's opacity slider is there, and a tap halves it")
    step("half layer", look=True)
    tap("Done: close the layer options")
    if find("Add a layer above", ui()):
        tap("Layers", None, True)
    eyedrop_at(int(w * .6), y, dens, "a see-through layer")
    check(options(), "the options open again")
    if check(menu_tap("Blend: "), "the layer's blend list opens"):
        check(menu_tap("Blend mode Multiply"), "Multiply is there")
    step("multiply", look=True)
    tap("Done: close the layer options")
    if find("Add a layer above", ui()):
        tap("Layers", None, True)
    step("under multiply", look=True)
    eyedrop_at(int(w * .4), y, dens, "under Multiply")


def menu_tap(words, wait=3):
    n = find(words, ui())
    if not n:
        return False
    tap_xy(n.cx, n.cy)
    time.sleep(wait)
    return True


def soft_png(path, w, h, rgb):
    """A see-through picture: a round patch of rgb fading to nothing."""
    raw = b""
    for y in range(h):
        row = bytearray()
        for x in range(w):
            d = ((x - w / 2) ** 2 + (y - h / 2) ** 2) ** .5 / (min(w, h) / 2)
            row += bytes(rgb) + bytes([max(0, min(255, int(255 * (1.2 - d) * 1.4)))])
        raw += b"\x00" + bytes(row)

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                           + chunk(b"IDAT", zlib.compress(raw, 1)) + chunk(b"IEND", b""))


def box_corner():
    """The top left cyan dot of the box in Distort: the strip and the bar at the foot are left out."""
    w, h, px = pixels()
    best = None
    for y in range(140, int(h * .88), 4):
        for x in range(140, w - 4, 4):
            o = (y * w + x) * 4
            if px[o] < 80 and px[o + 1] > 180 and px[o + 2] > 200 and (best is None or x + y < best[0] + best[1]):
                best = (x, y)
    return (best[0] + 8, best[1] + 8) if best else None


def blobs():
    """How much of the two see-through pictures' own colours is on the screen (pink, cyan), strip left out."""
    w, h, px = pixels()
    n = [0, 0]
    for y in range(0, h, 4):
        for x in range(140, w, 4):
            o = (y * w + x) * 4
            for i, (r, g, b) in enumerate(((230, 30, 120), (20, 181, 200))):
                if abs(px[o] - r) < 9 and abs(px[o + 1] - g) < 9 and abs(px[o + 2] - b) < 9:
                    n[i] += 1
    return n


def sent_png(what):
    """The page as JoyBrush exports it (Send to Studio): every picture Studio was given, smallest first. [] for none."""
    sh("run-as %s touch jbo_sent_mark" % PKG)
    time.sleep(1)
    menu_row("Export…", files_menu())
    time.sleep(2)
    if not menu_row("Choose a format  ›"):
        return []
    time.sleep(2)
    tap("Send to Studio", ui(), True, 2)
    buttons = [x for x in ui() if x.desc.startswith("Export Board")]
    if buttons:
        low = max(buttons, key=lambda x: x.cy)
        tap_xy(low.cx, low.cy)
    for _ in range(10):                    # "Where should I take it?" comes once a project is there, after preparing
        time.sleep(5)
        if tap("New project", ui(), True, 2):   # the sheet is another window, so "not in JoyBrush" says nothing
            break
    time.sleep(20)
    step("sent " + what, expect_jb=False)
    new = [f.strip() for f in sh("run-as %s find files/faditor/projects -name 'picture-*.png' -newer jbo_sent_mark" % PKG).split("\n")
           if f.strip().endswith(".png")]
    say("INFO", "[%s] pictures written: %d" % (what, len(new)))
    got = [adb("exec-out", "run-as", PKG, "cat", f, raw=True) for f in new]
    got = sorted((g for g in got if g[:4] == b"\x89PNG"), key=len)
    if not in_jb():
        sh("am start -n " + JB)
        wait_page()
    return got


def walk_collage():
    """Ten photos on one page (big, sideways, see-through), a mask, a clip, a blend, a merge and Undo, distort, paint,
    distort again, leaving in the middle: reopened and exported, the page is the same."""
    global size_now
    size_now = size()
    w, h = size_now
    bands("/tmp/base.png", 1600, 1200)            # sideways on a tall phone; small enough for ten layers on a cheap one
    push("/tmp/base.png", "base.png")
    names = []
    for i, (pw, ph) in enumerate(((3000, 4000), (4000, 3000), (800, 3200), (3200, 800), (2000, 2000), (640, 480))):
        bands("/tmp/p%d.png" % i, pw, ph, 3 + i)
        names.append("p%d.png" % i)
    for i, c in enumerate(((230, 30, 120), (20, 180, 200), (250, 220, 20))):
        soft_png("/tmp/s%d.png" % i, 500, 400, c)
        names.append("s%d.png" % i)
    for n in names:
        push("/tmp/" + n, n)
    new_drawing("--es jb_test_picture base.png")
    sh("am force-stop %s; logcat -c" % PKG)
    sh("am start -n %s --es jb_test_import %s" % (JB, ",".join(names)))
    for _ in range(40):
        time.sleep(3)
        if re.search(r"placed \d+ of|nothing placed", sh("logcat -d -s JoyBrushImport")):
            break
    time.sleep(6)
    wait_page()
    say("INFO", " / ".join(x.split("):")[-1].strip() for x in sh("logcat -d -v brief -s JoyBrushImport").split("\n") if "placed" in x)[:300])
    step("nine pictures on the photo", look=True)
    check(bool(re.search(r"placed 9 of 9", sh("logcat -d -s JoyBrushImport"))), "all nine pictures are placed")

    def shut():
        if find("Done: close the layer options", ui()):
            tap("Done: close the layer options")
        if find("Add a layer above", ui()):
            tap("Layers", None, True)

    def row(words, then=None):
        open_layers()
        if not menu_tap("tap again for its options"):
            shut()
            return False
        ok = menu_row(words)
        time.sleep(1.5)
        if ok and then:
            ok = menu_row(then)
            time.sleep(1.5)
        shut()
        return ok

    check(row("Show this layer only where the layer below has paint"), "the top picture clips to the one below")
    check(row("Choose how this layer mixes with the ones below", "Blend mode Multiply"), "Multiply is chosen")
    step("clipped and multiplied", look=True)
    check(row("Add mask"), "a mask is added, and painting goes to it")
    stroke(.2, .45, .8, .55, 600)
    time.sleep(2)
    step("mask painted", look=True)
    check(row("Merge down"), "the top two merge")
    time.sleep(2)
    merged = pixels()
    step("merged", look=True)
    check(tap("Undo (or tap", None, False, 2.5), "Undo is there")
    step("merge undone", look=True)
    check(tap("Redo (or tap", None, False, 2.5), "Redo is there")
    d = changed(merged, pixels())
    check(d < .003, "Undo and Redo of the merge give the merged page back (%.2f %% different)" % (d * 100))

    open_layers()
    tap("Add a layer above")
    time.sleep(1.5)
    shut()
    x0, y0, x1, y1 = page_box(w, h)

    def cross():
        pick_brush("Ink")
        stroke(.25, .25, .75, .75, 600)
        stroke(.75, .25, .25, .75, 600)
        time.sleep(2)

    def distort(dx, dy, what):
        tap("Select — tap a line", None, False, 2)
        if not find("Select all paint", ui()):
            tap("Select — tap a line", None, False, 2)
        if not check(menu_row("Select all paint"), "[%s] the layer's paint is selected" % what):
            return
        time.sleep(2)
        n = step("selected " + what, look=True)
        more = find("More actions for the selected paint", n)
        if more:
            tap_xy(more.cx, more.cy)
            time.sleep(1.5)
        check(menu_tap("Move each corner on its own", 1.5), "[%s] Distort corners is offered" % what)
        time.sleep(1)
        corner = box_corner()
        if not check(bool(corner), "[%s] a corner of the box can be seen" % what):
            return
        bx, by = corner
        before = pixels()
        swipe(bx, by, bx + dx, by + dy, 700)
        time.sleep(3)
        check(changed(before, pixels()) > .0005, "[%s] pulling a corner bends the paint" % what)
        step("distorted " + what, look=True)

    def tick():
        tap_xy(int(w * .818), int(h * .958))
        time.sleep(3)

    cross()
    distort(-int(w * .08), -int(h * .05), "first")
    tick()
    check(not find("More actions for the selected paint"), "the tick sets the bent paint down and puts the box away")
    step("first distort set down", look=True)
    pick_brush("Ink")
    stroke(.3, .5, .7, .5)
    time.sleep(2)
    step("painted after the distort", look=True)
    distort(int(w * .06), int(h * .03), "second")
    open_box = pixels()                             # leave with the box still open
    key("KEYCODE_HOME")
    time.sleep(8)
    check(comeback(), "the recent apps bring the open distort back")
    time.sleep(3)
    step("back with the box open", look=True)
    say("INFO", "coming back with the box open: %.2f %% different" % (changed(open_box, pixels()) * 100))
    tick()
    last = pixels()
    step("finished page", look=True)
    a = sent_png("before")
    key("KEYCODE_HOME")
    time.sleep(8)
    check(reopen(), "the collage opens again after a kill")
    time.sleep(3)
    d = changed(last, pixels())
    step("reopened collage", look=True)
    check(d < .003, "the reopened page is the page that was left (%.2f %% different)" % (d * 100))
    b = sent_png("after")
    if check(bool(a) and len(a) == len(b), "the page is exported before and after reopening (%d and %d pictures)" % (len(a), len(b))):
        off = 0
        for i, (one, two) in enumerate(zip(a, b)):
            open(OUT + "/sent_before_%d.png" % i, "wb").write(one)
            open(OUT + "/sent_after_%d.png" % i, "wb").write(two)
            if one != two:
                ea, eb = decode_png(one), decode_png(two)
                n = sum(1 for o in range(0, min(len(ea[3]), len(eb[3])), 37) if abs(ea[3][o] - eb[3][o]) > 3)
                say("INFO", "picture %d: %sx%s / %sx%s, sampled bytes off: %d" % (i, ea[0], ea[1], eb[0], eb[1], n))
                off += n + (ea[:3] != eb[:3])
        check(off == 0, "the exported picture is the same before and after reopening")

    check(reopen(), "opens again for the last pull")   # a fresh screen: the export's sheet is out of the way
    had = blobs()
    distort(int(w * .05), -int(h * .04), "killed")    # killed with a fresh pull still open
    held = pixels()
    key("KEYCODE_HOME")
    time.sleep(8)
    check(reopen(), "opens after being killed with the box open")
    time.sleep(3)
    say("INFO", "killed with the box open: %.2f %% from the box as it was, %.2f %% from before it" %
        (changed(held, pixels()) * 100, changed(last, pixels()) * 100))
    kept = blobs()
    say("INFO", "see-through paint on the page: %s before the last pull, %s after the kill" % (had, kept))
    check(changed(last, pixels()) < .06 and all(k > .8 * a > 0 for k, a in zip(kept, had)),
          "a kill with the box open keeps the paint, before or after the pull")
    step("after the kill", look=True)


def walk_reorder():
    """Ten layers (one clipped, one masked) dragged into a new order, undone and redone, ended and reopened; then dragged
    while an animation board plays. JoyBrush has no layer folders, so there are none to drag into."""
    w, h = size_now
    bands("/tmp/base.png", 1600, 1200)
    names = []
    for i, (pw, ph) in enumerate(((3000, 4000), (4000, 3000), (800, 3200), (3200, 800), (2000, 2000), (640, 480))):
        bands("/tmp/p%d.png" % i, pw, ph, 3 + i)
        names.append("p%d.png" % i)
    for i, c in enumerate(((230, 30, 120), (20, 180, 200), (250, 220, 20))):
        soft_png("/tmp/s%d.png" % i, 500, 400, c)
        names.append("s%d.png" % i)
    for n in ["base.png"] + names:
        push("/tmp/" + n, n)
    new_drawing("--es jb_test_picture base.png")
    sh("am force-stop %s; logcat -c" % PKG)
    sh("am start -n %s --es jb_test_import %s" % (JB, ",".join(names)))
    for _ in range(40):
        time.sleep(3)
        if re.search(r"placed \d+ of|nothing placed", sh("logcat -d -s JoyBrushImport")):
            break
    time.sleep(6)
    wait_page()
    check(bool(re.search(r"placed 9 of 9", sh("logcat -d -s JoyBrushImport"))), "all nine pictures are placed")
    tap_xy(int(w * .818), int(h * .958))       # the tick: the box from bringing pictures in would dim the page
    time.sleep(3)
    check(not find("More actions for the selected paint"), "the box from bringing the pictures in is put down")
    pick_brush("Ink")

    def shut():
        if find("Done: close the layer options", ui()):
            tap("Done: close the layer options")
        if find("Add a layer above", ui()):
            tap("Layers", None, True)

    def cells():
        """(name, x, y) of the layer cells on the screen, top one first."""
        got = [n for n in open_layers() if "tap to paint on it" in n.desc and n.b[3] > n.b[1]]
        return [(n.desc.split(" — ")[0], n.cx, n.cy) for n in sorted(got, key=lambda n: n.cy)]

    def order():
        o = [c[0] for c in cells()]
        shut()
        return o

    def row(words):
        open_layers()
        if not menu_tap("tap again for its options"):
            shut()
            return False
        ok = menu_row(words)
        time.sleep(1.5)
        shut()
        return ok

    check(row("Show this layer only where the layer below has paint"), "the top picture clips to the one below")
    check(row("Add mask"), "a mask is added")
    stroke(.2, .45, .8, .55, 600)
    time.sleep(2)

    def drag(frm, to):
        c = cells()
        say("INFO", "drag %s to the place of %s" % (c[frm][0], c[to][0]))
        sh("input draganddrop %d %d %d %d 900" % (c[frm][1], c[frm][2], c[to][1], c[to][2]))
        time.sleep(2)

    def undo_all(n, word="Undo (or tap"):
        for _ in range(n):
            tap(word, None, False, 2.5)

    start_order = order()
    start = pixels()
    step("ten layers before dragging", look=True)
    c = cells()
    check(len(c) >= 9, "the column shows the layers (%d)" % len(c))
    n = len(c)
    drag(0, 4)          # the clipped, masked top one down into the middle
    drag(n - 2, 0)      # one from near the bottom to the top
    drag(2, n - 1)      # one to the very bottom
    drag(1, 3)
    shut()
    moved_order = order()
    moved = pixels()
    step("dragged into a new order", look=True)
    say("INFO", "order before %s" % start_order)
    say("INFO", "order after  %s" % moved_order)
    check(moved_order != start_order and sorted(moved_order) == sorted(start_order), "the layers moved and none is missing")
    undo_all(4)
    check(order() == start_order, "four Undos give the old order back")
    d = changed(start, pixels())
    check(d < .003, "and the old picture, clip and mask with it (%.2f %% different)" % (d * 100))
    step("after four undos", look=True)
    undo_all(4, "Redo (or tap")
    check(order() == moved_order, "four Redos give the new order back")
    d = changed(moved, pixels())
    check(d < .003, "and the new picture (%.2f %% different)" % (d * 100))

    key("KEYCODE_HOME")
    time.sleep(8)
    check(reopen(), "opens again after being ended")
    time.sleep(3)
    check(order() == moved_order, "the new order is there after reopening")
    d = changed(moved, pixels())
    check(d < .003, "and the same picture (%.2f %% different)" % (d * 100))
    step("reopened after the drag", look=True)

    # an animation board over the lot, playing, and a layer dragged meanwhile
    tap("Tools", None, False, 2)
    check(menu_tap("Animation board"), "Tools offers an Animation board")
    swipe(int(w * .25), int(h * .40), int(w * .75), int(h * .62), 700)
    time.sleep(3)
    check(tap("Apply", None, True, 4), "the board is made")
    step("animation board made", look=True)
    nodes = ui()
    plays = [x for x in nodes if x.click and re.match(r"(?i)play", x.desc or x.text)]
    say("INFO", "play controls: %s" % [x.desc or x.text for x in plays])
    before_play = order()
    if check(bool(plays), "the board has a Play control"):
        tap_xy(plays[0].cx, plays[0].cy)
        time.sleep(2)
        c = cells()
        if check(len(c) >= 9, "the layer column opens while it plays (%d)" % len(c)):
            drag(0, 3)
            drag(len(c) - 1, 1)
        during = order()
        step("dragged while playing", look=True)
        check(during != before_play and sorted(during) == sorted(before_play), "layers move while it plays, none is missing")
        undo_all(2)
        check(order() == before_play, "two Undos after playing give the order back")
        step("undone after playing", look=True)
    key("KEYCODE_HOME")
    time.sleep(8)
    check(reopen(), "opens again with the board")
    time.sleep(3)
    check(order() == before_play, "the order is kept with the board")
    step("reopened with the board", look=True)


def walk_boards():
    """Many boards on one page: every kind, overlapping, tiny and huge; duplicated, removed, undone; the screen turned
    wide and cut short (as in split screen); Android ending the app in the middle of a resize."""
    w, h = size_now

    def tools(row):
        tap("Tools", None, False, 2)
        return menu_row(row) or menu_tap(row)      # the row itself: a board's own tab says "Animation, animation board" too

    def boards_menu():
        return tools("Boards…")

    def names():
        """The boards' names, read from the Boards list (scrolled to its end)."""
        if not boards_menu():
            return None
        time.sleep(1)
        cw = pixels()[0]
        if cw != w:
            shot("boards list in this window")
        seen = []
        for _ in range(12):
            rows = [n for n in ui() if n.text and n.text not in ("Boards", "Cancel")]
            fresh = [n.text for n in rows if n.text not in seen]
            seen += fresh
            if not fresh or len(rows) < 2:
                break
            swipe(rows[-1].cx, rows[-1].cy, rows[0].cx, rows[0].cy, 700)    # by its own rows, whatever the window
            time.sleep(1)
        if cw != w:
            shot("boards list after scrolling")
        key("KEYCODE_BACK")
        time.sleep(1.5)
        if "Page (clear selection)" not in seen:
            say("INFO", "the Boards list did not show: %s" % seen[:30])
            return None
        rest = seen[seen.index("Page (clear selection)") + 1:]
        return [t for t in rest if not t.startswith(("Play all", "Stop all", "Export Play"))]

    def put_down():
        """No board selected and no tile repeating, so the tabs of all boards show."""
        if boards_menu():
            time.sleep(1)
            menu_tap("Page (clear selection)")
        time.sleep(1.5)

    def make(row, box):
        if not check(tools(row), "Tools offers: " + row):
            return
        time.sleep(1.5)
        swipe(int(w * box[0]), int(h * box[1]), int(w * box[2]), int(h * box[3]), 600)
        time.sleep(2.5)
        if not tap("Apply", None, True, 3):
            tap("New document", None, False, 3)

    def tabs():
        return [n for n in ui() if " board. Tap to show" in n.desc]

    def hold(n):
        swipe(n.cx, n.cy, n.cx, n.cy, 900)
        time.sleep(1.5)

    new_drawing()
    pick_brush("Ink")
    for k in range(5):
        stroke(.1, .1 + k * .18, .9, .2 + k * .18)
    make("Image board", (.20, .20, .60, .42))
    make("Animation board", (.35, .30, .80, .55))
    make("Sprite board", (.20, .50, .60, .70))
    make("Animation board", (.45, .40, .52, .43))         # tiny
    make("Image board", (.14, .10, .98, .90))             # huge, over all of them
    make("Tile board", (.55, .55, .90, .75))
    time.sleep(2)
    first = names() or []
    say("INFO", "boards: %s" % first)
    check(len(first) >= 6, "six boards stand on one page")
    put_down()
    step("six boards", look=True)

    t = tabs()
    say("INFO", "tabs on screen: %s" % [n.desc.split(".")[0] for n in t])
    if check(bool(t), "a board's tab can be seen"):
        hold(t[0])
        step("a board's menu", look=True)
        if check(menu_tap("Duplicate board"), "its menu duplicates it"):
            time.sleep(1)
            if tap("Apply", None, True, 3) or tap("OK", None, True, 3):
                pass
            time.sleep(2)
            more = names()
            check(len(more or []) == len(first) + 1, "one more board (%d)" % len(more or []))
            tap("Undo (or tap", None, False, 2.5)
            check(names() == first, "one Undo takes the copy away")
    t = tabs()
    if check(bool(t), "a tab is there to remove"):
        hold(t[-1])
        if check(menu_tap("Remove board"), "its menu removes it"):
            time.sleep(1)
            tap("Remove", None, True, 2)
            time.sleep(1.5)
            less = names()
            check(len(less or []) == len(first) - 1, "one board fewer (%d)" % len(less or []))
            tap("Undo (or tap", None, False, 2.5)
            check(sorted(names() or []) == sorted(first), "one Undo brings it back")

    put_down()
    upright = pixels()
    try:
        for size, say_it in (("2160x1080", "turned wide"), ("1080x1100", "cut short as in split screen")):
            sh("wm size " + size)
            time.sleep(6)
            check(in_jb(), "still open %s" % say_it)
            check(names() == first, "all boards are there %s" % say_it)
            step("boards " + say_it, look=True)
    finally:
        sh("wm size %dx%d" % (w, h))        # as run.sh set it; "reset" is another height, so no picture could match
    time.sleep(6)
    d = changed(upright, pixels(), (150, 300, w - 20, h - 300))
    check(d < .02, "upright again the page looks as before (%.2f %% different)" % (d * 100))
    step("upright again", look=True)

    check(reopen(), "opens again with six boards")
    time.sleep(3)
    check(names() == first, "all boards are there after reopening")

    # Android ends the app while a board's edge is being dragged
    put_down()
    t = tabs()
    if check(bool(t), "a tab to select"):
        tap_xy(t[0].cx, t[0].cy)
        time.sleep(1.5)
        lock = [n for n in ui() if n.desc.startswith("Locked in place")]
        if lock:
            tap_xy(lock[0].cx, lock[0].cy)
            time.sleep(1.5)
        handles = [n for n in ui() if n.desc.startswith("Drag to resize") and 150 < n.cx < w - 40 and 200 < n.cy < h - 250]
        step("handles before the kill", look=True)
        if check(bool(handles), "a resize handle is on screen (%d)" % len(handles)):
            n = handles[-1]
            sh("input motionevent DOWN %d %d" % (n.cx, n.cy))
            for k in range(1, 6):
                sh("input motionevent MOVE %d %d" % (n.cx + k * 20, n.cy + k * 20))
            sh("am force-stop " + PKG)
            time.sleep(1)
            check(reopen(), "opens again after being ended mid-drag")
            time.sleep(3)
            check(names() == first, "all boards are there after the kill")
            step("after the kill mid-drag", look=True)


def walk_lecture():
    """A lecture's drawing side: eight pages of quick sketching, each interrupted (screen locked and woken, a call, another
    app, Home) and then ended by Android; a page written on a nearly full phone; and a kill with the pen down. No mark may
    be lost and no earlier page may change. (The sound is the screen recorder's, which has its own checks.)"""
    w, h = size_now
    spots = [(220 + k * 70, 560 + r * 130) for r in range(7) for k in range(10)]
    fill = "files/jb_fill_TEST.bin"

    def write(part):
        for row in range(0, len(part), 10):
            sh("; ".join("input swipe %d %d %d %d 40" % (x, y, x + 30, y + 45) for x, y in part[row:row + 10]))

    def marks(blank, part):
        now = pixels()
        return sum(changed(blank, now, (x - 6, y - 6, x + 40, y + 55), step=2) > .01 for x, y in part)

    def files():
        """md5 -> name of every drawing file the phone holds."""
        got = sh("find /sdcard/Documents/JoyCreatorTest /sdcard/Android/data/%s/files/joybrush -name '*.joybrush' -exec md5sum {} + 2>/dev/null" % PKG)
        return dict((m.group(1), m.group(2)) for m in re.finditer(r"(?m)^([0-9a-f]{32})\s+(.+)$", got))

    def locked():
        key("KEYCODE_SLEEP")
        time.sleep(8)
        key("KEYCODE_WAKEUP")
        time.sleep(1)
        sh("wm dismiss-keyguard")

    def call():
        adb("emu", "gsm", "call", "5550100")
        time.sleep(6)
        adb("emu", "gsm", "cancel", "5550100")

    def other_app():
        sh("am start -a android.settings.SETTINGS")
        time.sleep(6)

    def home():
        key("KEYCODE_HOME")
        time.sleep(6)

    breaks = (("screen locked", locked), ("a call", call), ("another app", other_app), ("Home", home))
    kept = {}
    try:
        for page in range(8):
            name, interrupt = breaks[page % 4]
            new_drawing()
            pick_brush("Ink")
            time.sleep(2)
            blank = pixels()
            if page == 6:                                    # nearly full: written as the app until it is refused
                sh("run-as %s dd if=/dev/zero of=%s bs=1048576" % (PKG, fill), 600)
                say("INFO", "page %d: free now %s" % (page + 1, sh("df -k /data | tail -1")))
            write(spots[:35])
            interrupt()
            if not in_jb():
                sh("am start -n " + JB)
                wait_page()
            time.sleep(2)
            write(spots[35:])
            time.sleep(2)
            n = marks(blank, spots)
            check(n == len(spots), "page %d: all %d marks are there after %s (%d)" % (page + 1, len(spots), name, n))
            left = pixels()
            key("KEYCODE_HOME")
            time.sleep(8)
            check(reopen(), "page %d: opens again after Android ends the app" % (page + 1))
            time.sleep(3)
            d = changed(left, pixels())
            check(d < .003, "page %d: reopened as it was left (%.2f %% different)" % (page + 1, d * 100))
            if page == 6:
                step("page written on a full phone", look=True)
                sh("run-as %s rm -f %s" % (PKG, fill))
            now = files()
            say("INFO", "page %d: %d drawing files" % (page + 1, len(now)))
            gone = [f for m, f in kept.items() if m not in now and not f.endswith("current.joybrush")]
            check(not gone, "page %d: every earlier page's file is untouched %s" % (page + 1, gone[:3]))
            kept.update(now)
    finally:
        sh("run-as %s rm -f %s" % (PKG, fill))

    # the worst moment: the app ended with the pen on the paper, mid-line
    step("last page", look=True)
    before = pixels()
    sh("input motionevent DOWN 200 1600; input motionevent MOVE 500 1650; input motionevent MOVE 800 1700")
    sh("am force-stop " + PKG)
    time.sleep(2)
    sh("am start -n " + JB)
    wait_page()
    time.sleep(3)
    d = changed(before, pixels(), (150, 500, w - 20, 1500))
    check(d < .003, "killed with the pen down: everything written before the line is there (%.2f %% different)" % (d * 100))
    step("after the kill with the pen down", look=True)


def walk_crawl():
    """Every control opened, looked at and left with Back, upright."""
    new_drawing()
    stroke(.1, .2, .9, .3)
    stroke(.1, .5, .9, .4)
    step("page")
    crawl_doors("up")
    step("page at the end")


def walk_crawl_side():
    """The same sideways, and turned back at the end."""
    new_drawing()
    stroke(.1, .2, .9, .3)
    turn(1)
    step("side page")
    crawl_doors("side")
    turn(0)
    step("up again")


def walk_edges():
    """Awkward cases: hidden and locked layers, undo 50, empty layers, kill mid-stroke, turning, quick switching."""
    new_drawing()
    ink = ink_from(lambda: stroke(.1, .2, .9, .2), wait=6)      # the first stroke waits for the shaders on the emulator
    check(ink > .0005, "a finger stroke paints on a new drawing (%.2f %% of the page)" % (ink * 100))
    step("first stroke")

    # hidden layer
    n = layer_menu()
    step("layer menu")
    check(menu_row("Hide", n), "Hide is in the layer menu")
    back() if find("Delete layer") else None
    ink = ink_from(lambda: stroke(.1, .5, .9, .5))
    p = shot("stroke on hidden layer")
    say("INFO", "a stroke on the hidden layer changed %.2f %%; words on screen: %s (%s)" % (ink * 100, note_words(), os.path.basename(p)))
    n = layer_menu()
    if not menu_row("Show", n):
        say("INFO", "no Show row: the layer showed itself again, or the menu did not open")
        back() if find("Delete layer") else None
    # locked layer
    n = layer_menu()
    check(menu_row("Lock", n), "Lock is in the layer menu")
    back() if find("Delete layer") else None
    ink = ink_from(lambda: stroke(.1, .6, .9, .6))
    p = shot("stroke on locked layer")
    say("INFO", "a stroke on the locked layer changed %.2f %%; words on screen: %s (%s)" % (ink * 100, note_words(), os.path.basename(p)))
    n = layer_menu()
    check(menu_row("Unlock", n), "Unlock is in the layer menu")
    back() if find("Delete layer") else None

    # undo 50, redo 50
    clean = pixels()
    for k in range(50):
        stroke(.05 + (k % 10) * .09, .05 + (k // 10) * .17, .1 + (k % 10) * .09, .18 + (k // 10) * .17, 60)
    time.sleep(2)
    full = pixels()
    step("fifty strokes")
    d = changed(clean, full)
    for _ in range(50):
        u = find("Undo (or tap", ui(1)) if _ == 0 else u
        tap_xy(u.cx, u.cy)
    time.sleep(3)
    now = pixels()
    shot("undone fifty")
    more = 0        # presses lost on the way in, or steps nobody made? Redo then says which: it needs the same number of presses, or fewer
    while changed(clean, pixels()) >= .0005 and more < 12:
        tap_xy(u.cx, u.cy)
        time.sleep(1.5)
        more += 1
    say("INFO", "extra Undo presses needed to clear the page: %d" % more)
    check(d > .002 and changed(clean, now) < .0005, "50 strokes (%.2f %%) then 50 Undo gives the page back (%.3f %% left over)" % (d * 100, changed(clean, now) * 100))
    r = find("Redo (or tap")
    for _ in range(50):
        tap_xy(r.cx, r.cy)
    time.sleep(3)
    again = 0
    while changed(full, pixels()) >= .0005 and again < 12:
        tap_xy(r.cx, r.cy)
        time.sleep(1.5)
        again += 1
    say("INFO", "extra Redo presses needed after 50: %d" % again)
    check(changed(full, pixels()) < .0005, "50 Redo puts all 50 strokes back (%.3f %% different)" % (changed(full, pixels()) * 100))
    shot("redone fifty")
    crashes("undo redo")

    # turning keeps the drawing
    turn(1)
    step("turned sideways", look=True)
    turn(0)
    time.sleep(2)
    check(changed(full, pixels()) < .02, "turning sideways and back keeps the drawing (%.2f %% different)" % (changed(full, pixels()) * 100))
    shot("turned back")

    # killed in the middle of a stroke
    w, h = size_now
    t = threading.Thread(target=lambda: swipe(300, h // 2, 800, h // 2 + 200, 4000))
    t.start()
    time.sleep(2)
    key("KEYCODE_HOME")
    t.join()
    time.sleep(3)
    sh("am force-stop " + PKG)
    check(reopen(), "opens again after Home in the middle of a stroke and a kill")
    step("after home and kill mid stroke", look=True)
    check(changed(full, pixels()) < .06, "the fifty strokes are still there (%.2f %% different: the cut-off stroke may be)" % (changed(full, pixels()) * 100))
    keep = pixels()
    time.sleep(1)
    t = threading.Thread(target=lambda: swipe(300, h // 2 + 100, 800, h // 2 + 300, 4000))
    t.start()
    time.sleep(2)
    sh("am force-stop " + PKG)     # no warning at all
    t.join()
    check(reopen(), "opens again after a kill with no warning mid-stroke")
    step("after a bare kill", look=True)
    check(changed(keep, pixels()) < .06, "and keeps the drawing (%.2f %% different)" % (changed(keep, pixels()) * 100))


def walk_quick():
    """A pro in a hurry: switching brushes, tools and layers between strokes; empty layers; selecting nothing."""
    new_drawing()
    nodes = open_layers()
    spots = {k: find(k, nodes) for k in ("tap again for the brushes", "tap again for the smudge", "tap again for the erasers", "tap a line to pick it",
                                       "Paint bucket", "Clone and heal", "Add a layer above")}
    for k, v in spots.items():
        check(v is not None, "button found: " + k)
    order = ["tap again for the brushes", "tap again for the erasers", "tap again for the smudge", "tap again for the brushes", "Paint bucket",
             "tap again for the brushes", "tap a line to pick it", "Clone and heal", "tap again for the brushes"]
    for k in range(36):
        s = spots[order[k % len(order)]]
        y = .05 + (k % 12) * .07
        if s:
            sh("input tap %d %d; input swipe %d %d %d %d 80" % (s.cx, s.cy, 250, int(500 + y * 1200), 850, int(520 + y * 1200)))
    time.sleep(2)
    step("after 36 quick switches", look=True)
    if not find("tap again for the brushes"):
        back()
    # layers added as fast as a finger can
    a = find("Add a layer above")
    for _ in range(12):
        if a:
            tap_xy(a.cx, a.cy)
    time.sleep(3)
    step("twelve quick layers", look=True)
    # an empty layer
    n = layer_menu()
    for row in ("Duplicate", "Merge down", "Freeze layer", "Clear layer", "Delete layer"):
        n = n if find("Delete layer", n) else layer_menu()
        got = menu_row(row, n)
        time.sleep(1)
        step("empty layer " + row)
        if not got:
            say("INFO", "no row '%s' on this layer" % row)
        n = ui()
        if find("Delete layer", n) or find("Blend", n):
            back()
        n = []
    # Select with nothing on the layer
    tap("tap a line to pick it")
    stroke(.2, .2, .8, .8)
    step("select nothing drag", look=True)
    tap("tap a line to pick it")
    n = step("select settings on an empty layer", look=True)
    for words in ("Select all paint", "Select all lines", "Select all"):
        if find(words, n):
            tap(words, n)
            step(words + " with nothing there", look=True)
            break
    back()
    if not in_jb():
        reopen(False)
    step("end")


def walk_export_empty():
    """Export and share with nothing drawn, by every row of the export menu."""
    new_drawing()
    tap("ask it to add layers")
    n = step("joybot chat")
    if not tap("=Files"[1:], n, True):
        tap("Files", n)
    n = step("files menu", look=True)
    if not (menu_row("Export…", n) or tap("Export", n)):
        say("FAIL", "no Export in Files")
        finish()
    n = step("export menu", look=True)
    rows = [x.text for x in n if x.text.startswith("Export as")]
    say("INFO", "export rows: %s" % rows)
    for row in rows:
        if not find(row, None, True):
            back()
            if not in_jb():
                reopen(False)
            tap("ask it to add layers")
            tap("Files") if not find("Files", None, True) else tap("Files", None, True)
            menu_row("Export…")
        before = front()
        if not menu_row(row):
            say("FAIL", "could not tap " + row)
            continue
        for q in range(4):
            shot("empty %s %d" % (row, q))
        step("empty " + row, look=True, expect_jb=False)
        say("INFO", "log: " + " / ".join(x.split("):", 1)[-1].strip() for x in sh("logcat -d -v brief -s JoyBrushExport JbPopups JoyBrushSave").split("\n")[-4:])[:500])
        say("INFO", "%s with nothing drawn: front %s; words: %s" % (row, front(), note_words()))
        if not in_jb():
            back()
            if not in_jb():
                reopen(False)


def walk_huge():
    """A 48 megapixel photo, a tiny page, and a phone with no room left."""
    bands("/tmp/huge.png", 8000, 6000)
    push("/tmp/huge.png", "huge.png")
    sh("am force-stop %s; logcat -c" % PKG)
    sh("am start -n %s --es jb_test_picture huge.png" % NEW)
    for q in range(8):
        time.sleep(2)
        shot("huge opening %d" % q)
    ok = bool(wait_page(90))
    step("huge photo", look=True, expect_jb=False)
    open(OUT + "/log_huge.txt", "w", encoding="utf-8").write(sh("logcat -d -v time", 90))
    say("INFO", " / ".join(x.split("):", 1)[-1].strip() for x in sh("logcat -d -v brief -s JoyBrushImport JbPopups").split("\n")[1:8])[:600])
    check(ok and in_jb(), "an 8000 x 6000 photo opens as a drawing")
    say("INFO", "page: " + " ".join(re.findall(r"page \d+x\d+", sh("logcat -d -s JoyBrushPage"))[-1:]))
    if ok:
        ink = ink_from(lambda: stroke(.1, .5, .9, .5))
        check(ink > .0001, "it can be painted on (%.2f %%)" % (ink * 100))
        step("painted on the huge photo", look=True)
        turn(1)
        step("huge sideways", look=True)
        turn(0)
        key("KEYCODE_HOME")     # a kill inside the autosave's 15 seconds may lose the last line; leaving first must not
        time.sleep(8)
        t0 = time.time()
        check(reopen(), "the huge drawing opens again after a kill (%d s)" % (time.time() - t0))
        step("huge reopened", look=True)
    # another huge picture onto it
    sh("am force-stop %s; logcat -c" % PKG)
    sh("am start -n %s --es jb_test_import huge.png,huge.png" % JB)
    for _ in range(30):
        time.sleep(3)
        if re.search(r"placed \d+ of|nothing placed", sh("logcat -d -s JoyBrushImport")):
            break
    time.sleep(4)
    step("two huge pictures brought in", look=True)
    say("INFO", " / ".join(x.split("):")[-1].strip() for x in sh("logcat -d -v brief -s JoyBrushImport").split("\n") if "placed" in x or "memory" in x)[:400] or "no answer in 90 s")


def walk_tiny():
    """A 24 x 24 page: draw, fill, gradient, text, select, export."""
    png("/tmp/tiny.png", 24, 24, (250, 240, 200))
    push("/tmp/tiny.png", "tiny.png")
    new_drawing("--es jb_test_picture tiny.png")
    say("INFO", "page: " + " ".join(re.findall(r"page \d+x\d+", sh("logcat -d -s JoyBrushPage"))[-1:]))
    step("tiny page", look=True)
    ink = ink_from(lambda: stroke(.4, .5, .6, .5))
    step("tiny painted", look=True)
    say("INFO", "a stroke across the tiny page changed %.2f %%" % (ink * 100))
    hold("Paint bucket")
    n = step("tiny bucket settings", look=True)
    check(tap("straight gradient", n), "the bucket is set to a straight gradient")
    back()
    ink = ink_from(lambda: stroke(.15, .2, .9, .9, 700), wait=4)      # from the empty paper, not from the blob
    say("INFO", "words after the gradient drag: " + note_words())
    check(ink > .01, "a gradient drag with no colour picked yet fills (%.2f %%)" % (ink * 100))
    step("tiny gradient", look=True)
    tap("type words in a font")
    n = step("tiny text", look=True)
    sh("input text Hello")
    time.sleep(1)
    step("tiny text typed", look=True)
    for w in ("Done", "Place", "Add", "OK"):
        if tap(w, None, True):
            break
    time.sleep(3)
    step("tiny text placed", look=True)
    tap("tap a line to pick it")
    stroke(.2, .4, .8, .6)
    step("tiny select", look=True)


def walk_full():
    """The phone fills up while drawing: what is said, and what is kept."""
    new_drawing()
    for k in range(4):
        stroke(.1, .1 + k * .1, .9, .1 + k * .1)
    time.sleep(8)
    key("KEYCODE_HOME")
    time.sleep(5)
    sh("am start -n " + JB)
    wait_page()
    time.sleep(2)
    kept = pixels()
    free = sh("df -k /data | tail -1").split()
    say("INFO", "free before: %s" % " ".join(free))
    left = int(free[3])
    sh("fallocate -l %d /data/local/tmp/jbfull.bin || dd if=/dev/zero of=/data/local/tmp/jbfull.bin bs=1048576 count=%d" % ((left - 200) * 1024, left // 1024), 600)
    sh("dd if=/dev/zero of=/data/local/tmp/jbfull2.bin bs=4096 count=100000", 120)
    say("INFO", "free now: %s" % sh("df -k /data | tail -1"))
    ink = ink_from(lambda: stroke(.1, .6, .9, .6))
    stroke(.1, .7, .9, .7)
    say("INFO", "a stroke on a full phone changed %.2f %%" % (ink * 100))
    for k in range(6):
        time.sleep(4)
        shot("full %d" % k)
    n = step("full phone while drawing", look=True)
    say("INFO", "words on a full phone: " + note_words(n))
    full = pixels()
    # FULL-1 (jb-checks): with marks that cannot be saved, JoyBrush's own Home and then Back both ask first.
    for way, go in (("Home", lambda: tap("your drawing is kept")), ("Back", back)):
        go()
        time.sleep(1.5)
        n = step("leaving by %s on a full phone" % way, look=True, expect_jb=False)
        asked = find("newest marks aren", n) and find("Leave anyway", n) and find("Stay", n, True)
        check(asked, "%s asks before leaving marks that cannot be saved: %s" % (way, note_words(n)))
        if not asked:
            break
        tap("Stay", n, True)
        check(in_jb() and changed(full, pixels()) < .002, "Stay after %s keeps JoyBrush open with the marks (%.2f %% different)" % (way, changed(full, pixels()) * 100))
    if not in_jb():
        sh("am start -n " + JB)
        wait_page()
    key("KEYCODE_HOME")
    time.sleep(6)
    if not comeback():
        sh("am start -n " + JB)
        wait_page()
    n = step("back on a full phone", look=True)
    say("INFO", "coming back on a full phone changed %.2f %% of the page" % (changed(full, pixels()) * 100))
    say("INFO", "words after coming back: " + note_words(n))
    sh("rm -f /data/local/tmp/jbfull.bin /data/local/tmp/jbfull2.bin")
    time.sleep(2)
    stroke(.1, .8, .9, .8)
    time.sleep(16)         # the message about the full phone goes, and the owed save runs
    last = pixels()
    key("KEYCODE_HOME")
    time.sleep(6)
    check(reopen(), "opens after the phone had been full")
    now = pixels()
    step("reopened after full", look=True)
    check(changed(last, now) < .002, "everything drawn before, during and after the full phone is kept (%.2f %% different)" % (changed(last, now) * 100))
    say("INFO", "against the picture saved before it filled: %.2f %% different" % (changed(kept, now) * 100))
    say("INFO", " / ".join(x.split("):")[-1].strip() for x in sh("logcat -d -v brief -s JoyBrushSave").split("\n")[-12:])[:900])


def pick_brush(name, shelf="All"):
    """A brush from the drawer by its name, scrolling the drawer to it."""
    def shown():
        """The drawer's brushes, once the screen reader sees them (the first look after it opens can still be the old screen)."""
        for _ in range(4):
            time.sleep(1)
            n = ui()
            if find("Hold for its settings.", n):
                return True
        return False
    tap("tap again for the brushes")
    if not shown():             # that tap only put the brush in hand
        tap("tap again for the brushes")
        if not shown():
            return False
    for _ in range(4):               # it opens on the shelf of the brush in hand: go to the one asked for
        n = ui()
        if find(shelf + " brushes", n):
            tap(shelf + " brushes", n)
            time.sleep(2)
            break
        rows = [x for x in n if "Scroll" in x.cls and x.b[3] - x.b[1] > 200]
        if not rows:
            break
        list_ = max(rows, key=lambda x: x.b[2] - x.b[0])
        side = [x for x in rows if x is not list_ and x.b[2] <= list_.b[0] + 40 and abs(x.b[3] - list_.b[3]) < 200]   # the shelf names, not the tool strip
        if not side:
            break
        b = side[0].b
        swipe((b[0] + b[2]) // 2, b[3] - 60, (b[0] + b[2]) // 2, b[1] + 60, 400)
        time.sleep(1)
    for turn_no in range(18):        # nine looks down the drawer, then nine back up: it opens at the brush in hand
        n = ui()
        hit = [x for x in n if x.desc.startswith(name + ".") or x.text == name]
        if hit:
            tap_xy(hit[0].cx, hit[0].cy)
            time.sleep(1.5)
            return True
        rows = [x for x in n if "Scroll" in x.cls and x.b[3] - x.b[1] > 200]
        if not rows:
            break
        b = max(rows, key=lambda x: x.b[2] - x.b[0]).b      # the widest: the open layer column and the drawer's shelf names scroll too
        ends = (b[3] - 40, b[1] + 40) if turn_no < 9 else (b[1] + 40, b[3] - 40)
        swipe((b[0] + b[2]) // 2, ends[0], (b[0] + b[2]) // 2, ends[1], 500)
        time.sleep(1)
    back()
    return False


def files_menu():
    """Joybot's menu, turned to Files."""
    tap("ask it to add layers")
    n = ui()
    if not find("Export…", n, True):
        f = find("Files:", n)
        if f:
            tap_xy(f.cx, f.cy)
            time.sleep(1.5)
        n = ui()
    return n


def export_as(row):
    """Joybot > Files > Export > [row], as a person does it; the newest files and what was said."""
    menu_row("Export…", files_menu())
    ok = menu_row(row)
    time.sleep(5)
    shot("exported " + row)
    new = sh("find /sdcard -newer /sdcard/jbo_mark -type f 2>/dev/null | grep -v ui.xml | tail -6").replace("\n", " ")
    say("INFO", "%s: %s; newest files: %s" % (row, note_words(), new[:500]))
    return ok


def walk_job_sketch():
    """A first sketch: pencil, a layer of ink over it, a fill, an eraser, a fix with Undo, out as a picture, away and back."""
    sh("touch /sdcard/jbo_mark")
    new_drawing()
    check(pick_brush("Pencil"), "the pencil is found in the brush drawer")
    step("pencil picked", look=True)
    ink = ink_from(lambda: [stroke(.2 + k * .06, .2, .3 + k * .06, .7, 250) for k in range(6)], wait=6)
    check(ink > .0005, "pencil lines show (%.2f %%)" % (ink * 100))
    step("pencil sketch", look=True)
    n = open_layers()
    check(tap("Add a layer above", n), "a layer is added")
    check(pick_brush("Ink"), "the ink pen is found")
    for a in ((.2, .3, .8, .3), (.8, .3, .8, .7), (.8, .7, .2, .7), (.2, .7, .2, .3)):
        stroke(*a)
    time.sleep(2)
    step("ink box", look=True)
    tap("tap to pick, or drag")
    step("colour picker", look=True)
    back()
    tap("Paint bucket")
    x0, y0, x1, y1 = page_box(*size_now)
    ink = ink_from(lambda: tap_xy(int(x0 + (x1 - x0) * .7), int(y0 + (y1 - y0) * .5)), wait=4)
    check(ink > .01, "a bucket tap in the ink box fills it, no colour picked yet (%.1f %%)" % (ink * 100))
    step("bucket fill", look=True)
    before = pixels()
    tap("tap again for the erasers")
    ink = ink_from(lambda: stroke(.65, .4, .9, .6), wait=2)     # over the box's side and its fill, both on this layer
    check(ink > .0002, "the eraser rubs out (%.2f %%)" % (ink * 100))
    step("erased", look=True)
    tap("Undo (or tap")
    time.sleep(1)
    left = changed(before, pixels())
    check(left < .002, "one Undo gives the rubbed part back (%.2f %% left)" % (left * 100))
    check(export_as("Export as JPEG  ›"), "Export as JPEG is there")
    step("after the export", look=True, expect_jb=False)
    if not in_jb():
        back()
    last = pixels()
    key("KEYCODE_HOME")
    time.sleep(8)
    check(reopen(), "the sketch opens again")
    d = changed(last, pixels())
    check(d < .01, "as it was left (%.2f %% different)" % (d * 100))
    step("sketch reopened", look=True)


def walk_job_photo():
    """A photo edit: open it, clone, smudge, the layer's menu, words on it, out as a JPEG."""
    sh("touch /sdcard/jbo_mark")
    bands("/tmp/photo.png", 3000, 4000)
    push("/tmp/photo.png", "photo.png")
    new_drawing("--es jb_test_picture photo.png")
    step("photo open", look=True)
    w, h = size_now
    tap("Clone and heal")
    swipe(int(w * .35), int(h * .35), int(w * .35), int(h * .35), 1200)
    time.sleep(1)
    step("clone source set", look=True)
    ink = ink_from(lambda: stroke(.5, .6, .9, .6, 700), wait=4)
    check(ink > .001, "clone paints on the photo (%.2f %%)" % (ink * 100))
    step("cloned", look=True)
    tap("tap again for the smudge")
    # The empty layer above the photo is in hand; the clone just above painted on it, so take a new empty one.
    tap("Add a layer above", open_layers())
    time.sleep(1.5)
    stroke(.1, .5, .9, .5, 700)
    time.sleep(.6)
    shot("smudge on an empty layer")
    say("INFO", "words when an empty layer is smudged: " + note_words())
    rows = [x for x in ui() if "tap to paint on it" in x.desc or "tap again for its options" in x.desc]
    if rows:
        low = max(rows, key=lambda x: x.cy)     # the photo is the lowest
        tap_xy(low.cx, low.cy)
        time.sleep(1.5)
    ink = ink_from(lambda: stroke(.1, .5, .9, .5, 700), wait=4)
    check(ink > .0001, "smudge moves the photo's paint on the photo's own layer (%.2f %%)" % (ink * 100))
    step("smudged", look=True)
    layer_menu()
    step("photo layer menu", look=True)
    back()
    tap("type words in a font")
    sh("input text Holiday")
    time.sleep(1)
    step("words typed", look=True)
    check(tap("Place", None, True), "Place puts the words down")
    time.sleep(2)
    step("words placed", look=True)
    check(export_as("Export as JPEG  ›"), "Export as JPEG is there")
    step("photo exported", look=True, expect_jb=False)


def walk_job_notes():
    """Lecture notes: quick small writing without a stop, the record row, out to another app and back by the recent apps."""
    new_drawing()
    pick_brush("Ink")
    a = pixels()
    for row in range(8):
        cmd = []
        for k in range(12):
            x, y = 220 + k * 55, 560 + row * 120
            cmd.append("input swipe %d %d %d %d 40" % (x, y, x + 30, y + 45))
        sh("; ".join(cmd))
    time.sleep(3)
    p = pixels()
    n = sum(changed(a, p, (220 + k * 55 - 6, 560 + r * 120 - 6, 220 + k * 55 + 40, 560 + r * 120 + 55), step=2) > .01
            for r in range(8) for k in range(12))
    check(n == 96, "all 96 quick marks are on the page (%d)" % n)
    step("notes written", look=True)
    files_menu()
    n = step("record row", look=True)
    check(find("Record the screen", [x for x in n if x.text]) is not None, "Record the screen is in Files")
    back()
    last = pixels()
    key("KEYCODE_HOME")
    time.sleep(4)
    check(comeback(), "the recent apps bring the notes back")
    time.sleep(2)
    step("notes back", look=True)
    d = changed(last, pixels())
    check(d < .01, "the notes are as they were left (%.2f %% different)" % (d * 100))


def walk_frozen(rounds=7):
    """Does the screen keep up after the brush drawer closes? (12-22: twice the picture still showed the drawer when the app
    had closed it.) Searches the drawer to its ends, closes it by Back, and compares the picture with the one before."""
    new_drawing()
    open_layers()
    tap("Add a layer above")
    time.sleep(3)
    stuck = 0
    for k in range(rounds):
        before = pixels()
        pick_brush("No such brush")
        time.sleep(3)
        d = changed(before, pixels())
        if d < .02:
            say("INFO", "round %d: the screen is back (%.2f %%)" % (k, d * 100))
            continue
        open_now = find("Hold for its settings.", ui()) is not None
        time.sleep(6)
        d = changed(before, pixels())
        say("INFO", "round %d: %.1f %% still differs 10 s later; the app says the drawer is %s" % (k, d * 100, "open" if open_now else "closed"))
        if open_now or d < .02:
            back()
            continue
        stuck += 1
        step("stuck %d" % k, look=True)
        pid = sh("pidof " + PKG).split()[0]
        adb("root"); time.sleep(4); adb("wait-for-device")
        for name, cmd in (("gfxinfo", "dumpsys gfxinfo %s framestats" % PKG), ("flinger", "dumpsys SurfaceFlinger"),
                          ("window", "dumpsys window windows"), ("threads", "debuggerd -b " + pid), ("java", "debuggerd -j " + pid),
                          ("top", "top -H -b -n 1 -p " + pid)):
            open("%s/stuck%d_%s.txt" % (OUT, k, name), "w", encoding="utf-8").write(sh(cmd, 90))
        open("%s/stuck%d_logcat.txt" % (OUT, k), "w", encoding="utf-8").write(sh("logcat -d -v time -t 4000", 90))
        adb("unroot"); time.sleep(4); adb("wait-for-device")
        say("INFO", "after the dumps: %.1f %% differs" % (changed(before, pixels()) * 100))
        tap("Paint bucket"); time.sleep(3)
        say("INFO", "after a tool tap: %.1f %% differs" % (changed(before, pixels()) * 100))
        stroke(.3, .3, .6, .4); time.sleep(3)
        step("stuck %d after a tap" % k, look=True)
        key("KEYCODE_HOME"); time.sleep(4)
        reopen(kill=False)
        say("INFO", "after Home and back: %.1f %% differs" % (changed(before, pixels()) * 100))
    check(stuck == 0, "the screen kept up with the app every time (%d of %d stuck)" % (stuck, rounds))


def walk_share_paint():
    """JBO-15: a picture shared into Joy Creator as from a screenshot (its own task), painted in JoyBrush, left by Home, found
    in the recent apps. Needs the folder chosen first (the script does)."""
    bands("/tmp/shared.png", 600, 800)
    push("/tmp/shared.png", "shared.png")
    # from a public place, as another app's file would be: the app's own folder is refused from outside (OutsideDoor)
    sh("cp /sdcard/Android/data/%s/files/shared.png /sdcard/Download/shared.png" % PKG)
    sh("am force-stop " + PKG)
    time.sleep(2)
    sh("am start -n %s/com.fadcam.joyfolder.studio.ShareInActivity -a android.intent.action.SEND -t image/png "
       "--eu android.intent.extra.STREAM file:///sdcard/Download/shared.png" % PKG)
    for _ in range(20):
        time.sleep(2)
        if find("Paint in JoyBrush"):
            break
    step("shared", look=True, expect_jb=False)
    if not check(tap("Paint in JoyBrush"), "a shared picture offers Paint in JoyBrush"):
        return
    time.sleep(8)
    wait_page()
    check(in_jb(), "the picture opens in JoyBrush")
    stroke(.2, .5, .8, .5)
    time.sleep(3)
    last = pixels()
    key("KEYCODE_HOME")
    time.sleep(5)
    check(comeback(), "JoyBrush is in the recent apps after a share")
    time.sleep(2)
    d = changed(last, pixels())
    check(d < .01, "the drawing is as it was left (%.2f %% different)" % (d * 100))
    step("back from recents", look=True)


PACK_BRUSH = '{"format":"joybrush.brush","version":6,"id":"supplies.test-pack-stripes","name":"TEST pack stripes","engine":"stamp","tip":{"corner":2,"aspect":0,"hardness":{"base":0.55},"minPx":1},"size":{"base":70},"opacity":{"base":1},"flow":{"base":1},"spacing":1.3,"tipTexture":{"enabled":true,"source":"image","image":"stripes_256.png","scale":1,"depth":{"base":1},"edge":0.1},"sizeJitter":0,"angleJitter":0,"paper":{"influence":0.3,"directional":0,"wet":0.2},"accumulate":"buildup","blend":"normal","smoothing":0.2,"license":"CC0","assets":{"stripes_256.png":"iVBORw0KGgoAAAANSUhEUgAAAQAAAAEACAAAAAB5Gfe6AAAC+0lEQVR4nNXOsQ0AAAzCMP5/mp7AaDW7paSjjL57PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7fmA9nxAez6gPR/Qng9ozwe05wPa8wHt+YD2fEB7PqA9H9CeD2jPB7TnA9rzAe35gPZ8QHs+oD0f0J4PaM8HtOcD2vMB7aMHtD+tF4dySBUQZgAAAABJRU5ErkJggg=="}}'


def walk_pack_brush():
    """IMP-d: a brush that came in a pack is on the shelf, can be chosen, is the one in hand, and paints."""
    top = "/sdcard/Documents/JoyCreatorTest/Supplies/Packs/TEST_pack"
    os.makedirs("/tmp/pack", exist_ok=True)
    open("/tmp/pack/joypack.json", "w").write(json.dumps({"id": "test-pack", "name": "TEST pack", "contents": [
        {"socket": "brush", "file": "brushes/TEST pack stripes.brush.json"}]}))
    open("/tmp/pack/b.json", "w").write(PACK_BRUSH)
    sh("mkdir -p '%s/brushes'" % top)
    adb("push", "/tmp/pack/joypack.json", top + "/joypack.json")
    adb("push", "/tmp/pack/b.json", top + "/brushes/TEST pack stripes.brush.json")
    sh("am force-stop " + PKG)
    time.sleep(2)
    new_drawing()
    time.sleep(6)
    said = [x for x in sh("logcat -d -s JoyBrushImport", 60).split("\n") if "folder brushes" in x]
    say("INFO", "read: " + (said[-1][-160:] if said else "nothing said"))
    pick_brush("Ink")
    plain = pixels()
    stroke(.2, .3, .8, .3, 900)
    time.sleep(2)
    a = pixels()
    check(pick_brush("TEST pack stripes", "Paint"), "the pack's brush is on the shelf and can be tapped")
    step("pack brush picked", look=True)
    b = pixels()
    stroke(.2, .55, .8, .55, 900)
    time.sleep(2)
    c = pixels()
    x0, y0, x1, y1 = page_box(*size_now)
    h = y1 - y0
    ink = changed(plain, a, (x0, int(y0 + h * .2), x1, int(y0 + h * .4)), step=2)
    pack = changed(b, c, (x0, int(y0 + h * .45), x1, int(y0 + h * .65)), step=2)
    check(pack > .001, "it paints (%.2f %% of its band; the Ink stroke above %.2f %%)" % (pack * 100, ink * 100))
    step("pack brush painted", look=True)
    tap("tap again for the brushes")
    time.sleep(3)
    step("the shelf after", look=True)
    back()


def walk_mash(seed=7, n=420):
    """A toddler: random taps, holds, drags and Backs all over JoyBrush (this walk's own finger, not the system's tool)."""
    rng = random.Random(seed)
    new_drawing()
    w, h = size_now
    left = 0
    trail = []
    for k in range(n):
        x, y = rng.randint(10, w - 10), rng.randint(30, h - 60)
        if rng.random() < .35:      # little hands go for the buttons
            x = rng.choice([44, 44, 44, 1021, rng.randint(30, w - 30)])
            y = 52 if x not in (44, 1021) else y
        r = rng.random()
        if r < .55:
            cmd = "input tap %d %d" % (x, y)
        elif r < .70:
            cmd = "input swipe %d %d %d %d %d" % (x, y, x, y, rng.randint(600, 1300))
        elif r < .97:
            cmd = "input swipe %d %d %d %d %d" % (x, y, rng.randint(10, w - 10), rng.randint(60, h - 60), rng.randint(60, 600))
        else:
            cmd = "input keyevent KEYCODE_BACK"
        trail.append(cmd)
        sh(cmd)
        if k % 7 == 6:
            f = front()
            if crashes("mash %d" % k):
                say("INFO", "the last moves: " + "; ".join(trail[-14:]))
                shot("mash crash %d" % k)
            if "JoyBrushActivity" not in f:
                left += 1
                if left <= 12:
                    shot("mash out %d" % k)
                    say("INFO", "mash %d: went to %s after %s" % (k, f, "; ".join(trail[-7:])))
                sh("am start -n " + JB)
                time.sleep(4)
        if k % 60 == 59:
            step("mash %d" % k, expect_jb=False)
    open(OUT + "/trail.txt", "w").write("\n".join(trail))
    say("INFO", "left JoyBrush %d times in %d moves" % (left, n))
    for _ in range(5):
        if find("tap again for the brushes"):
            break
        back()
        if not in_jb():
            sh("am start -n " + JB)
            time.sleep(4)
    step("mash end", look=True)
    check(reopen(), "opens after the mashing and a kill")
    step("mash reopened", look=True)


def walk_mash2():
    walk_mash(seed=23)


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        WALKS[sys.argv[1]]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    finish()
