#!/usr/bin/env python3
"""LOB-DEMO gate: every clip in app/src/main/assets/lobby_demos is one the lobby can play well, and the app stays small.

The names and numbers come from HeroDemo.java, so there is one place to change them. No clips at all is fine: a room
without one keeps its usual box. Usage: python -B tools/check_lobby_demos.py [folder]   (exit 1 on a problem)
"""
import os
import re
import struct
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RULES = os.path.join(ROOT, "app/src/main/java/com/fadcam/ui/lobby/hero/HeroDemo.java")
CLIPS = os.path.join(ROOT, "app/src/main/assets/lobby_demos")
HOLDS = (b"moov", b"trak", b"mdia", b"minf", b"stbl")


def rules():
    s = open(RULES, encoding="utf-8").read()
    n = {k: int(v) for k, v in re.findall(r"static final int ((?:CLIP|ALL)_\w+) = (\d+);", s)}
    rooms = re.search(r"enum Room \{([^}]*)\}", s).group(1)
    return n, [r.strip().lower() + ".mp4" for r in rooms.split(",")]


def boxes(b, at, end):
    while at + 8 <= end:
        size, kind = struct.unpack(">I4s", b[at:at + 8])
        head = 8
        if size == 1:
            size, head = struct.unpack(">Q", b[at + 8:at + 16])[0], 16
        elif size == 0:
            size = end - at
        if size < head or at + size > end:
            return
        yield kind, at + head, at + size
        at += size


def tracks(b):
    """[{type, codec, w, h, ms}] of an MP4 file."""
    out = []

    def walk(at, end, t):
        for kind, a, z in boxes(b, at, end):
            mine = t
            if kind == b"trak":
                mine = {}
                out.append(mine)
            if kind in HOLDS:
                walk(a, z, mine)
            elif t is None:
                continue
            elif kind == b"tkhd":
                w, h = struct.unpack(">II", b[z - 8:z])
                t["w"], t["h"] = w >> 16, h >> 16
            elif kind == b"mdhd":
                scale, length = struct.unpack(">IQ" if b[a] == 1 else ">II", b[a + (20 if b[a] == 1 else 12):][:12 if b[a] == 1 else 8])
                t["ms"] = 1000 * length // max(1, scale)
            elif kind == b"hdlr":
                t["type"] = b[a + 8:a + 12].decode("latin-1")
            elif kind == b"stsd":
                t["codec"] = b[a + 12:a + 16].decode("latin-1")
    walk(0, len(b), None)
    return out


def problems(path, name, n, names):
    b = open(path, "rb").read()
    if name not in names:
        return ["is not a room's name; it must be one of " + ", ".join(names)]
    bad = []
    if len(b) > n["CLIP_MAX_BYTES"]:
        bad.append("is %.1f MB; at most %.1f" % (len(b) / 1048576, n["CLIP_MAX_BYTES"] / 1048576))
    all_tracks = tracks(b)
    v = [t for t in all_tracks if t.get("type") == "vide"]
    if len(v) != 1:
        return bad + ["is not an MP4 with one picture track"]
    v = v[0]
    if any(t.get("type") == "soun" for t in all_tracks):
        bad.append("has a sound track; the lobby is silent, so it is only weight")
    if v.get("codec") not in ("avc1", "avc3"):
        bad.append("is %s; it must be H.264, which every phone plays" % v.get("codec"))
    if (v.get("w"), v.get("h")) != (n["CLIP_W"], n["CLIP_H"]):
        bad.append("is %sx%s; it must be %dx%d" % (v.get("w"), v.get("h"), n["CLIP_W"], n["CLIP_H"]))
    if not n["CLIP_MIN_MS"] <= v.get("ms", 0) <= n["CLIP_MAX_MS"]:
        bad.append("lasts %.1f s; %g to %g" % (v.get("ms", 0) / 1000, n["CLIP_MIN_MS"] / 1000, n["CLIP_MAX_MS"] / 1000))
    return bad


def main(argv):
    where = argv[0] if argv else CLIPS
    n, names = rules()
    files = sorted(f for f in os.listdir(where)) if os.path.isdir(where) else []
    bad, total = 0, 0
    for f in files:
        p = os.path.join(where, f)
        total += os.path.getsize(p)
        for what in problems(p, f, n, names):
            bad += 1
            print("FAIL %s %s" % (f, what))
    if total > n["ALL_MAX_BYTES"]:
        bad += 1
        print("FAIL all the clips together are %.1f MB; at most %.0f" % (total / 1048576, n["ALL_MAX_BYTES"] / 1048576))
    print("lobby demos: %d clips, %.1f MB, %d problems" % (len(files), total / 1048576, bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
