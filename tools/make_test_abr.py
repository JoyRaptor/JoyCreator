"""Writes a synthetic Photoshop .abr (v6.1) for the brush-import workload (PP-d): N sampled brushes with raw 8-bit tips.
Usage: py -I make_test_abr.py out.abr [brushes=500] [tip=256]"""
import struct, sys


def u32(v): return struct.pack(">I", v)
def u16s(s): return b"".join(struct.pack(">H", ord(c)) for c in s)
def string_id(s): return u32(len(s)) + s.encode("ascii")
def key(k): return u32(0) + k.ljust(4).encode("ascii") if len(k) <= 4 else string_id(k)
def item(k, v): return key(k) + v
def long_v(v): return b"long" + u32(v)
def text_v(s): return b"TEXT" + u32(len(s)) + u16s(s)
def list_v(values): return b"VlLs" + u32(len(values)) + b"".join(values)
def body(name, class_id, items): return u32(len(name)) + u16s(name) + string_id(class_id) + u32(len(items)) + b"".join(items)
def objc(class_id, items): return b"Objc" + body("", class_id, items)


def pad4(b): return b + b"\0" * (-len(b) % 4)


def main(out, count=500, tip=256):
    brushes, samples = [], b""
    for i in range(count):
        uuid = "tip-%04d" % i
        sampled = objc("sampledBrush", [item("sampledData", text_v(uuid)), item("Dmtr", long_v(tip))])
        brushes.append(objc("null", [item("Nm  ", text_v("TEST bench brush %d" % i)), item("Brsh", sampled)]))
        pixels = bytes(((x * 7 + i) ^ (y * 3)) & 255 for y in range(tip) for x in range(tip))
        entry = bytes([len(uuid)]) + uuid.encode("ascii") + b"\0" * 10 + struct.pack(">iiii", 0, 0, tip, tip) + struct.pack(">HB", 8, 0) + pixels
        samples += u32(len(entry)) + pad4(entry)
    desc = u32(16) + body("", "null", [item("Brsh", list_v(brushes))])
    data = struct.pack(">HH", 6, 1)
    for name, payload in (("samp", samples), ("desc", desc)):
        data = pad4(data + b"8BIM" + name.encode("ascii") + u32(len(payload)) + payload)
    open(out, "wb").write(data)
    print(out, len(data), "bytes,", count, "brushes")


if __name__ == "__main__":
    main(sys.argv[1], *(int(a) for a in sys.argv[2:4]))
