"""STU-5a checks for the cloud emulator (the Note 9 queue script does the same sums in PowerShell).

  stu5a_check.py geom  shot.png x0 y0 x1 y1   colour spans inside the timeline box: the clip strip row (green clip A,
                                              red clip B) and the text block row (purple), as one JSON line
  stu5a_check.py timing log.txt               PASS/FAIL lines for preview timing from `logcat -v epoch -s PreviewTiming`

Standard library only (the runner has no Pillow).
"""
import json
import re
import struct
import sys
import zlib


def read_png(path):
    data = open(path, "rb").read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", "not a PNG"
    pos, idat, w = 8, b"", 0
    while pos < len(data):
        ln, typ = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + ln]
        if typ == b"IHDR":
            w, h, depth, ctype = struct.unpack(">IIBB", body[:10])
            assert depth == 8 and ctype in (2, 6), "only 8-bit RGB/RGBA"
            bpp = 4 if ctype == 6 else 3
        elif typ == b"IDAT":
            idat += body
        pos += 12 + ln
    raw = zlib.decompress(idat)
    stride = w * bpp
    rows, prev, i = [], bytearray(stride), 0
    for _ in range(h):
        f = raw[i]
        line = bytearray(raw[i + 1:i + 1 + stride])
        i += 1 + stride
        if f == 1:
            for x in range(bpp, stride):
                line[x] = (line[x] + line[x - bpp]) & 255
        elif f == 2:
            for x in range(stride):
                line[x] = (line[x] + prev[x]) & 255
        elif f == 3:
            for x in range(stride):
                a = line[x - bpp] if x >= bpp else 0
                line[x] = (line[x] + ((a + prev[x]) >> 1)) & 255
        elif f == 4:
            for x in range(stride):
                a = line[x - bpp] if x >= bpp else 0
                b, c = prev[x], prev[x - bpp] if x >= bpp else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(line)
        prev = line
    return w, h, bpp, rows


def is_green(r, g, b): return g > 140 and r < 100 and b < 100
def is_red(r, g, b): return r > 150 and g < 80 and b < 80
def is_purple(r, g, b): return b > 150 and g < 100 and 60 < r < 170 and b > r + 50   # the text block fill (~100,46,188)


def spans(rows, bpp, y, x0, x1, test):
    xs = [x for x in range(x0, x1) if test(*rows[y][x * bpp:x * bpp + 3])]
    return (min(xs), max(xs), len(xs)) if xs else None


def geom(path, x0, y0, x1, y1):
    w, h, bpp, rows = read_png(path)
    x1, y1 = min(x1, w), min(y1, h)
    best = {}
    # the text lane sits under the overview bar and ruler at the top of the timeline box (that bar draws a purple line too)
    for name, tests, ys in (("strip", (is_green, is_red), y0), ("text", (is_purple,), y0 + (y1 - y0) * 15 // 100)):
        top = (0, -1)
        for y in range(ys, y1, 2):
            n = sum(1 for x in range(x0, x1, 2) if any(t(*rows[y][x * bpp:x * bpp + 3]) for t in tests))
            if n > top[0]:
                top = (n, y)
        best[name] = top[1]
    out = {"stripY": best["strip"], "textY": best["text"]}
    if best["strip"] >= 0:
        out["green"] = spans(rows, bpp, best["strip"], x0, x1, is_green)
        out["red"] = spans(rows, bpp, best["strip"], x0, x1, is_red)
    if best["text"] >= 0:
        out["purple"] = spans(rows, bpp, best["text"], x0, x1, is_purple)
    print(json.dumps(out))


# The seeded timing project (Stu5aSeed "timing"): model starts 0, 1900, 5300, 7300, 10300; blends open at 1900 and 5300.
EXPECT_BLEND = {0: 1900, 1: 5300}
EXPECT_START = {1: 2500, 2: 5900, 3: 7300, 4: 10300}


SPEED = {0: 2.0, 1: 0.5}
MODEL_START = {1: 1900, 2: 5300, 3: 7300, 4: 10300}   # where each clip starts (clips overlap at the blends)


def timing(path):
    ticks, blends = [], []
    for line in open(path, encoding="utf-8", errors="replace"):
        m = re.match(r"\s*(\d+\.\d+)\s.*PreviewTiming: tick head=(-?\d+) sel=(\d+) blend=(\w+)(?: pos=(-?\d+))?", line)
        if m:
            ticks.append((float(m.group(1)), int(m.group(2)), int(m.group(3)), m.group(4) == "true",
                          int(m.group(5)) if m.group(5) is not None else None))
            continue
        m = re.search(r"PreviewTiming: blend-open seam=(\d+) editorMs=(-?\d+) modelMs=(-?\d+)", line)
        if m:
            blends.append(tuple(int(g) for g in m.groups()))
    res = []
    print(f"INFO timing: {len(ticks)} ticks, {len(blends)} blend lines")
    if len(ticks) < 20:
        print("FAIL timing: fewer than 20 playhead ticks logged (did playback start? did the trace extra reach the editor?)")
        return
    for seam, want in EXPECT_BLEND.items():
        got = [b for b in blends if b[0] == seam]
        if not got:
            print(f"FAIL timing blend {seam}: never opened (expected at {want} ms)")
            continue
        _, ed, model = got[0]
        ok = model == want and want - 20 <= ed <= want + 150
        print(f"{'PASS' if ok else 'FAIL'} timing blend {seam}: opened at editor {ed} ms, model {model} ms, expected {want} (-20..+150)")
    for sel, want in EXPECT_START.items():
        first = next((t for t in ticks if t[2] == sel and not t[3]), None)
        if first is None:
            print(f"FAIL timing clip {sel}: never played (expected from {want} ms)")
            continue
        if first[4] is not None:
            # The clip's start as the playhead places it: head minus the player's position at the clip's speed. A slow
            # decoder start makes the first tick late but must not move where the clip sits (that is what captions follow).
            placed = first[1] - first[4] / SPEED.get(sel, 1.0)
            start = MODEL_START[sel]
            # ...and it goes on from where the blend left it, never replaying its head (first tick not before `want`).
            ok = abs(placed - start) <= 60 and first[1] >= want - 60
            print(f"{'PASS' if ok else 'FAIL'} timing clip {sel}: placed at {placed:.0f} ms (head {first[1]} at player {first[4]} ms), model start {start} (+-60), first tick {want} or later (-60)")
        else:
            ok = want - 60 <= first[1] <= want + 250
            print(f"{'PASS' if ok else 'FAIL'} timing clip {sel}: first playing tick at {first[1]} ms, expected {want} (-60..+250)")
    worst_fwd, worst_back, stall = 0, 0, 0
    worst_at = None
    for a, b in zip(ticks, ticks[1:]):
        dw = (b[0] - a[0]) * 1000.0
        if dw > 1500:      # paused or a long gap in the trace: not a playback step
            continue
        dh = b[1] - a[1]
        fwd = dh - dw
        if fwd > worst_fwd:
            worst_fwd, worst_at = fwd, (a[1], b[1])
        if dh < worst_back:
            worst_back = dh
        if dh < dw - 60:
            stall += dw - dh
    print(f"{'PASS' if worst_fwd <= 150 else 'FAIL'} timing no forward jump: worst step {worst_fwd:.0f} ms more than the clock"
          f"{'' if worst_at is None else f' ({worst_at[0]} -> {worst_at[1]} ms)'} (limit 150)")
    print(f"{'PASS' if worst_back >= -40 else 'FAIL'} timing no backward jump: worst {worst_back} ms (limit -40)")
    print(f"INFO timing playhead stalls (held while the clock ran): {stall:.0f} ms in all")
    end = max(t[1] for t in ticks)
    print(f"{'PASS' if end >= 11800 else 'FAIL'} timing played to the end: last tick {end} ms (want 11800 or more; total 12300)")


HANDLE_DP = 11   # EditorTimelineView.HANDLE_WIDTH_DP: a selected clip's trim handles sit over its own two ends


def plan(g, den):
    """Where to grab clip A's right trim handle and how far to drag it (about 1 s): "x y dx", or "-1 -1 0"."""
    gr, rl = (g.get("green") or [-1, -1])[1], (g.get("red") or [-1])[0]
    if gr < 0 or rl < 0 or not g.get("purple"):
        return "-1 -1 0"
    hp = HANDLE_DP * den / 160.0
    ppm = (rl - (g["green"][0] - hp)) / 5000.0          # A's start (under its left handle) to B's start = 5000 ms
    x = (gr + rl) // 2 if rl - gr > 8 else int(gr - 2 * den / 160)
    return f"{int(x)} {g['stripY']} {int(1000 * ppm)}"


def verdict(a, b, den):
    hp = HANDLE_DP * den / 160.0
    if not all(d.get(k) for d in (a, b) for k in ("green", "red", "purple")):
        print("FAIL trim: clip A, clip B or the text block not found before or after the trim")
        return
    ppm = (a["red"][0] - (a["green"][0] - hp)) / 5000.0
    shift = a["red"][0] - b["red"][0]              # B moved left by the trim (ripple)
    moved = a["purple"][0] - b["purple"][0]        # the text block's move on screen
    trimmed = shift / ppm
    print(f"INFO trim: {ppm:.4f} px per ms; A's start {a['green'][0]} -> {b['green'][0]} px; B moved {shift} px "
          f"({trimmed:.0f} ms); text block moved {moved} px; text {((a['purple'][0] - a['red'][0]) / ppm):.0f} ms after "
          f"B's start before, {((b['purple'][0] - b['red'][0]) / ppm):.0f} ms after")
    if abs(a["green"][0] - b["green"][0]) > 4:
        print("FAIL trim: the timeline scrolled or zoomed during the drag (A's start moved): no verdict")
        return
    print(("PASS" if trimmed >= 300 else "FAIL") + f" trim: the drag trimmed clip A by {trimmed:.0f} ms and B followed (want 300 or more)")
    if trimmed < 300:
        return
    ok = abs(moved - shift) <= max(6, 0.15 * shift)
    print(("PASS" if ok else "FAIL") + f" trim: the text block redrew at once, moved {moved} px with B's {shift} px "
          f"(a stale block moves 0)")


if __name__ == "__main__":
    if sys.argv[1] == "plan":
        print(plan(json.loads(sys.argv[2]), int(sys.argv[3])))
    elif sys.argv[1] == "verdict":
        verdict(json.loads(sys.argv[2]), json.loads(sys.argv[3]), int(sys.argv[4]))
    if sys.argv[1] == "geom":
        geom(sys.argv[2], *map(int, sys.argv[3:7]))
    elif sys.argv[1] == "timing":
        timing(sys.argv[2])
