"""Picture maths and project files for stu8-pause-scrub-blend-note9.ps1 (the PC side of three STU-8 phone checks).

Ported from tools/cloud/emulator/scripts/stu8_scrub_frame.sh, stu8_blend_pause.sh and stu8_export_return.sh; the
pixel rules are the same, only scaled to the screenshot's width where the emulator script used fixed pixels of its
1080 x 2220 screen.

  stu8_shotmath.py colour   shot.png            "R G B": the film's colour (median of the coloured points of the preview), or "-1 -1 -1"
  stu8_shotmath.py around   shot.png            "A S": beside the picture, how solid the window is (255 = solid, 0 = a hole) and how
                                                much of that strip carries the editor's hatching (per thousand); "-1 -1" unreadable
  stu8_shotmath.py frame    shot.png [more...]  the frame number the test film shows in each picture (-1 when unreadable)
  stu8_shotmath.py cyan     shot.png            cyan (ticked-box) points in the tick-box column, as a 1080-wide-equivalent count
  stu8_shotmath.py exportnow shot.png           "x y": the mint-to-lime Export button, in screenshot pixels, or nothing
  stu8_shotmath.py project  scrub|export|blend  <project id> <out.json>   the TEST project file (names carry TEST)

Reads PNGs with Pillow when it is installed, else with the standard library only (slower).
"""
import json
import struct
import sys
import zlib


def load(p, alpha=False):
    """(width, height, bytes per pixel, pixel bytes); with alpha, four bytes a pixel when Pillow reads the picture"""
    try:
        from PIL import Image
    except ImportError:
        Image = None
    if Image is not None:
        im = Image.open(p).convert("RGBA" if alpha else "RGB")
        w, h = im.size
        return w, h, 4 if alpha else 3, im.tobytes()
    d = open(p, "rb").read()
    w, h = struct.unpack(">II", d[16:24])
    ct = d[25]
    i = 8
    idat = b""
    while i < len(d):
        ln = struct.unpack(">I", d[i:i + 4])[0]
        t = d[i + 4:i + 8]
        if t == b"IDAT":
            idat += d[i + 8:i + 8 + ln]
        i += 12 + ln
    raw = zlib.decompress(idat)
    bpp = 4 if ct == 6 else 3
    st = w * bpp
    out = bytearray()
    prev = bytearray(st)
    p = 0
    for y in range(h):
        f = raw[p]
        p += 1
        line = bytearray(raw[p:p + st])
        p += st
        for x in range(st):
            a = line[x - bpp] if x >= bpp else 0
            b = prev[x]
            c = prev[x - bpp] if x >= bpp else 0
            if f == 1:
                line[x] = (line[x] + a) & 255
            elif f == 2:
                line[x] = (line[x] + b) & 255
            elif f == 3:
                line[x] = (line[x] + (a + b) // 2) & 255
            elif f == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        out += line
        prev = line
    return w, h, bpp, out


def colour(path):
    try:
        w, h, bpp, a = load(path)
    except Exception:
        return "-1 -1 -1"
    rs = []
    gs = []
    bs = []
    for y in range(int(h * 0.12), int(h * 0.62), 6):               # the preview, away from the bars above and below
        for x in range(int(w * 0.25), int(w * 0.75), 6):
            i = (y * w + x) * bpp
            r, g, b = a[i], a[i + 1], a[i + 2]
            if max(r, g, b) - min(r, g, b) > 50:
                rs.append(r)
                gs.append(g)
                bs.append(b)
    if len(rs) < 200:
        return "-1 -1 -1"
    rs.sort()
    gs.sort()
    bs.sort()
    m = len(rs) // 2
    return "%d %d %d" % (rs[m], gs[m], bs[m])


def around(path):
    """The strip left of an upright film, where the editor draws its dark hatching. A picture of the screen is see-through
    (alpha 0) and plain black there when the window has a hole in it with nothing behind (STU-8z: before Android 12 a
    SurfaceView's hole was the whole preview). Two readings, because a phone may hand its picture over without alpha:
    the mean alpha, and the share of points that are not black (the hatching), per thousand."""
    try:
        w, h, bpp, a = load(path, alpha=True)
    except Exception:
        return "-1 -1"
    n = total = lit = 0
    for y in range(int(h * 0.15), int(h * 0.70), 8):
        for x in range(int(w * 0.02), int(w * 0.09), 4):
            i = (y * w + x) * bpp
            total += a[i + 3] if bpp == 4 else 255
            if max(a[i], a[i + 1], a[i + 2]) > 20:
                lit += 1
            n += 1
    if not n:
        return "-1 -1"
    return "%d %d" % (total // n, lit * 1000 // n)


def frame_no(path):
    try:
        w, h, bpp, a = load(path)
        xs = []
        ys = []
        for y in range(int(h * 0.05), int(h * 0.72), 2):            # the preview only
            for x in range(0, w, 2):
                i = (y * w + x) * bpp
                if a[i + 1] > 170 and a[i] < 100 and a[i + 2] < 100:
                    xs.append(x)
                    ys.append(y)
        if len(xs) < 300:
            return -1
        xs.sort()
        ys.sort()
        k = len(xs) // 200
        x0, x1, y0, y1 = xs[k], xs[-1 - k], ys[k], ys[-1 - k]       # the green frame: 680 x 340 in the film, from (20, 220)
        if x1 - x0 < 200 or y1 - y0 < 100:
            return -1
        n = 0
        for b in range(11):
            vx = 40 + b * 58 + 23
            vy = 390
            sx = int(x0 + (vx - 20) * (x1 - x0) / 680.0)
            sy = int(y0 + (vy - 220) * (y1 - y0) / 340.0)
            i = (sy * w + sx) * bpp
            if a[i] + a[i + 1] + a[i + 2] > 384:
                n |= 1 << b
        return n
    except Exception:
        return -1


def cyan(path):
    try:
        w, h, bpp, a = load(path)
    except Exception:
        return ""
    s = w / 1080.0
    n = 0
    for y in range(int(h * 0.15), int(h * 0.92)):
        for x in range(int(100 * s), int(146 * s)):
            i = (y * w + x) * bpp
            if a[i + 2] > 170 and a[i] < 110 and a[i + 1] > 120:
                n += 1
    return str(int(n / (s * s)))


def exportnow(path):
    try:
        w, h, bpp, a = load(path)
    except Exception:
        return ""
    s = w / 1080.0
    xs = []
    ys = []
    for y in range(int(h * 0.30), int(h * 0.97), 2):
        for x in range(0, w, 2):
            i = (y * w + x) * bpp
            r, g, b = a[i], a[i + 1], a[i + 2]
            if g > 225 and r < 195 and b < 205 and g - r > 50:      # the mint-to-lime button
                xs.append(x)
                ys.append(y)
    if len(xs) < 400 * s * s:
        return ""
    xs.sort()
    ys.sort()
    return "%d %d" % (xs[len(xs) // 2], ys[len(ys) // 2])


def clip(n, name, ms, uri):
    return {"id": "bp-clip-0000-4000-8000-00000000000%d" % n, "name": name, "sourceUri": uri,
            "inPointMs": 0, "outPointMs": ms, "sourceDurationMs": ms, "speedMultiplier": 1.0, "audioMuted": True,
            "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False,
            "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}


def project(kind, pid, out):
    export = {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}
    if kind in ("scrub", "export"):
        main = {"id": "sf-main-0000-4000-8000-000000000001", "sourceUri": "project://TEST_stu8_frames.mp4", "inPointMs": 0,
                "outPointMs": 40000, "sourceDurationMs": 40000, "speedMultiplier": 1.0, "audioMuted": True,
                "volumeLevel": 1.0, "rotationDegrees": 0, "flipHorizontal": False, "flipVertical": False,
                "cropPreset": "none", "cropLeft": 0.0, "cropTop": 0.0, "cropRight": 1.0, "cropBottom": 1.0}
        d = {"schemaVersion": 7, "id": pid, "name": "TEST stu8 " + ("scrub frame" if kind == "scrub" else "export return"),
             "createdAt": 1795889329454, "lastModified": 1795889706543,
             "timeline": {"clips": [main], "overlayClips": [], "rippleMode": "ripple", "audioClips": [], "textOverlays": []},
             "canvasPreset": "original", "exportSettings": export}
    else:
        d = {"schemaVersion": 7, "id": pid, "name": "TEST stu8 blend pause", "createdAt": 1795889329454,
             "lastModified": 1795889706543,
             "timeline": {"clips": [clip(1, "red", 14000, "project://TEST_stu8_red.mp4"),
                                    clip(2, "blue", 24000, "project://TEST_stu8_blue.mp4"),
                                    clip(3, "green", 14000, "project://TEST_stu8_green.mp4")],
                          "overlayClips": [], "rippleMode": "ripple", "audioClips": [], "textOverlays": [],
                          "clipsOverlapAtTransitions": True,
                          "transitions": [{"type": "GL_SHADER", "durationMs": 8000, "clipIndex": 0, "glTransitionId": "cross_dissolve"},
                                          {"type": "CROSS_DISSOLVE", "durationMs": 8000, "clipIndex": 1}]},
             "canvasPreset": "original", "exportSettings": export}
    with open(out, "w") as f:
        json.dump(d, f)


def main():
    cmd = sys.argv[1]
    if cmd == "colour":
        print(colour(sys.argv[2]))
    elif cmd == "around":
        print(around(sys.argv[2]))
    elif cmd == "frame":
        print(*[frame_no(p) for p in sys.argv[2:]])
    elif cmd == "cyan":
        print(cyan(sys.argv[2]))
    elif cmd == "exportnow":
        print(exportnow(sys.argv[2]))
    elif cmd == "project":
        project(sys.argv[2], sys.argv[3], sys.argv[4])
    else:
        sys.exit("unknown command " + cmd)


if __name__ == "__main__":
    main()
