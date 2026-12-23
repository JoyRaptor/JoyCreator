"""Writes Procreate-shaped test brushes (IMP-b) with an archive in the real NSKeyedArchiver layout, built by CPython's
own binary-plist writer (plistlib), not by Joy Brush's test code, so the reader is checked against an independent writer.

What is real here and what is not: the archive LAYOUT is NSKeyedArchiver's ($archiver / $version / $top {root: UID} /
$objects with "$null" first, values as UIDs into $objects, strings and arrays as their own objects, NSArray as
{NS.objects, $class}); the brush KEYS (name, maxSize, plotSpacing, ...) are the ones Joy Brush's importer reads, taken
from its spec. A file Procreate itself wrote is still the only proof of the keys and their units.

Usage: py -I make_test_procreate.py <out folder>
Writes: TEST Round.brush, TEST Pastel.brush, TEST set.brushset (three brushes and brushset.plist).
"""
import io, os, plistlib, struct, sys, zipfile, zlib
from plistlib import UID


def png(width, height, pixel):
    """An 8-bit greyscale PNG with real pixels (pixel(x, y) -> 0..255)."""
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    raw = b"".join(b"\0" + bytes(pixel(x, y) for x in range(width)) for y in range(height))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 0, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def disc(size, soft):
    r = size / 2.0
    def f(x, y):
        d = ((x + 0.5 - r) ** 2 + (y + 0.5 - r) ** 2) ** 0.5 / r
        if d >= 1: return 0
        return int(255 * (1 - d) ** (1 if soft else 0.15))
    return f


class Archiver:
    """The NSKeyedArchiver object table: $objects[0] is "$null", every object is added once, references are UIDs."""

    def __init__(self):
        self.objects = ["$null"]
        self.classes = {}

    def add(self, value):
        self.objects.append(value)
        return UID(len(self.objects) - 1)

    def cls(self, name, chain):
        if name not in self.classes:
            self.classes[name] = self.add({"$classname": name, "$classes": chain})
        return self.classes[name]

    def value(self, v):
        """How an archiver stores one brush value: numbers and booleans inline, everything else as a UID."""
        if v is None: return UID(0)
        if isinstance(v, (bool, int, float)): return v
        if isinstance(v, str): return self.add(v)
        if isinstance(v, bytes): return self.add(v)
        if isinstance(v, list):
            slot = self.add(None)
            self.objects[slot.data] = {"NS.objects": [self.ref(x) for x in v], "$class": self.cls("NSArray", ["NSArray", "NSObject"])}
            return slot
        if isinstance(v, dict):
            slot = self.add(None)
            self.objects[slot.data] = {"NS.keys": [self.add(k) for k in v], "NS.objects": [self.ref(x) for x in v.values()],
                                       "$class": self.cls("NSDictionary", ["NSDictionary", "NSObject"])}
            return slot
        raise TypeError(type(v))

    def ref(self, v):
        """An element of an NSArray is always a UID (a number becomes its own object)."""
        r = self.value(v)
        return r if isinstance(r, UID) else self.add(r)


def archive(brush):
    a = Archiver()
    root = a.add(None)            # $objects[1], the root, as an archiver writes it
    body = {k: a.value(v) for k, v in brush.items()}
    body["$class"] = a.cls("SilicaBrush", ["SilicaBrush", "NSObject"])
    a.objects[root.data] = body
    return plistlib.dumps({"$version": 100000, "$archiver": "NSKeyedArchiver", "$top": {"root": root}, "$objects": a.objects},
                          fmt=plistlib.FMT_BINARY, sort_keys=False)


ROUND = {"name": "TEST Round", "authorName": "jb-tools test", "maxSize": 23.0, "minSize": 0.05, "plotSpacing": 0.12,
         "shapeAngle": 17.0, "dynamicsPressureSize": 0.5, "shapeCount": 1, "bundledShapePath": None,
         "dynamicsPressureSizeCurve": ["{0, 0}", "{0.5, 0.35}", "{1, 1}"]}
PASTEL = {"name": "TEST Pastel", "authorName": "jb-tools test", "maxSize": 31.0, "plotSpacing": 0.2, "grainDepth": 0.35,
          "textureScale": 4.0, "plotJitter": 0.2}
INK = {"name": "TEST Ink", "authorName": "jb-tools test", "maxSize": 0.15, "plotSpacing": 0.05, "dynamicsPressureSize": 0.8}


def brush_zip(brush, shape=None, grain=None, folder=""):
    files = [(folder + "Brush.archive", archive(brush))]
    if shape: files.append((folder + "Shape.png", shape))
    if grain: files.append((folder + "Grain.png", grain))
    return files


def write_zip(path, files):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in files:
            z.writestr(name, data)
    print(path, os.path.getsize(path), "bytes")


def main(out):
    os.makedirs(out, exist_ok=True)
    shape, grain = png(64, 64, disc(64, False)), png(128, 128, lambda x, y: (x * 37 + y * 91 + (x * y) % 53) & 255)
    write_zip(os.path.join(out, "TEST Round.brush"), brush_zip(ROUND, shape=shape))
    write_zip(os.path.join(out, "TEST Pastel.brush"), brush_zip(PASTEL, shape=png(64, 64, disc(64, True)), grain=grain))
    ids = ["5E0C1D2A-0000-4000-8000-00000000000%d" % i for i in (1, 2, 3)]
    files = []
    for uuid, b in zip(ids, (INK, ROUND, PASTEL)):
        files += brush_zip(b, shape=shape, folder=uuid + "/")
    files.append(("brushset.plist", plistlib.dumps({"name": "TEST set", "brushes": ids}, fmt=plistlib.FMT_BINARY)))
    write_zip(os.path.join(out, "TEST set.brushset"), files)


if __name__ == "__main__":
    main(sys.argv[1])
