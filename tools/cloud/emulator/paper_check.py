#!/usr/bin/env python3
"""The PC's side of the bench step `papers` (PAP-c, jb_paper_decode.sh).
  paper_check.py make <folder>          a person's own paper: a grey JPEG height and its .paper.json
  paper_check.py check <log> <folder>   every checksum the phone logged against this checkout's files; exit 1 on any fault"""
import json
import os
import re
import sys
import zlib

import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..")
ASSETS = os.path.join(ROOT, "joybrush", "assets", "paper")
sys.path.insert(0, os.path.join(ROOT, "joybrush", "tools", "paper"))
from pack import pack  # noqa: E402


def crc(a):
    return "%08x" % (zlib.crc32(a.tobytes()) & 0xFFFFFFFF)


def surfaces():
    with open(os.path.join(ASSETS, "catalogue.json"), encoding="utf-8") as f:
        return json.load(f)["surfaces"]


def make(folder):
    os.makedirs(folder, exist_ok=True)
    s = next(x for x in surfaces() if x.get("packed") is False and x["size"] == 1024)
    Image.open(os.path.join(ASSETS, s["file"])).convert("L").save(os.path.join(folder, "mine_height.jpg"), quality=92)
    own = {k: v for k, v in s.items() if k not in ("fluid", "fluidTexelPx", "fluidHexTexels")}
    own.update(id="mine", name="Mine", file="mine_height.jpg")
    with open(os.path.join(folder, "Mine.paper.json"), "w", encoding="utf-8") as f:
        json.dump({"format": "joy-paper", "version": 1, "surface": own}, f)


def check(log, folder):
    text = open(log, encoding="utf-8", errors="replace").read()
    said = {m[0]: m[1:] for m in re.findall(r"papers: read (\S+) (\d+)x(\d+) grey=(\w+) first=(\w+) made=(\w+)", text)}
    faults, right = [], 0
    for s in surfaces():
        name = s["file"]
        if name not in said:
            faults.append("%s was not read" % name)
            continue
        w, h, grey, first, made = said[name]
        want = np.asarray(Image.open(os.path.join(ASSETS, name)))
        if s.get("packed") is False:
            ok = (int(w), int(h)) == want.shape[::-1] and grey == "true" and first == crc(want) and made == crc(pack(want, s["slopeRange"])[0])
        else:
            ok = first == crc(want[..., 0]) and made == crc(want)
        right += ok
        if not ok:
            faults.append("%s: the phone read %s made %s" % (name, first, made))
    print("paper pictures read as on the PC: %d of %d" % (right, len(surfaces())))
    got = np.fromfile(os.path.join(folder, "jpeg.grey"), np.uint8).astype(int)
    want = np.asarray(Image.open(os.path.join(folder, "mine_height.jpg"))).astype(int).ravel()
    off = np.abs(got - want).max() if got.size == want.size else 999
    print("a grey JPEG height: largest difference from the PC's reading %d of 255" % off)
    if off > 2:
        faults.append("the JPEG height is read wrong")
    for word in ("PASS shipped", "PASS own"):
        if word not in text:
            faults.append("no '%s'" % word)
    if text.count("opened again on") != 2 or "papers: DONE" not in text:
        faults.append("the drawings were not opened again")
    faults += [line.strip() for line in text.splitlines() if "papers:" in line and "FAILED" in line]
    for f in faults[:40]:
        print("FAULT", f)
    print("PAPER CHECK", "FAIL" if faults else "PASS")
    return 1 if faults else 0


if __name__ == "__main__":
    sys.exit(make(sys.argv[2]) if sys.argv[1] == "make" else check(sys.argv[2], sys.argv[3]))
