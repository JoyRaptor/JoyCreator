"""Describe an APK so that the PC can rebuild it exactly while downloading only what it does not have (apk_delta.py).

Usage:  python -I apk_map.py <apk> [<apk> ...]      writes <apk>.map beside each one

The map is gzip( one line of JSON + "\n" + the "skeleton" ). The JSON holds the APK's size and SHA-256 and, for each
entry, where its stored (maybe compressed) bytes sit: [offset, length, crc32, method]. The skeleton is every byte of
the APK that is NOT entry data (headers, alignment padding, signing block, directory), in file order.
"""
import gzip
import hashlib
import json
import struct
import sys
import zipfile


def data_offset(f, info):
    f.seek(info.header_offset)
    head = f.read(30)
    if head[:4] != b"PK\x03\x04":
        raise ValueError(f"bad local header for {info.filename}")
    name_len, extra_len = struct.unpack("<HH", head[26:30])
    return info.header_offset + 30 + name_len + extra_len


def make_map(apk):
    with open(apk, "rb") as f, zipfile.ZipFile(f) as z:
        entries = sorted([data_offset(f, i), i.compress_size, i.CRC, i.compress_type] for i in z.infolist())
        f.seek(0, 2)
        size = f.tell()
        skeleton = bytearray()
        at = 0
        for off, length, _, _ in entries:
            if off < at:
                raise ValueError("entries overlap")
            f.seek(at)
            skeleton += f.read(off - at)
            at = off + length
        f.seek(at)
        skeleton += f.read(size - at)
        f.seek(0)
        sha = hashlib.sha256()
        for block in iter(lambda: f.read(1 << 20), b""):
            sha.update(block)
    head = json.dumps({"size": size, "sha256": sha.hexdigest(), "entries": entries}, separators=(",", ":"))
    with open(apk + ".map", "wb") as out:
        out.write(gzip.compress(head.encode() + b"\n" + bytes(skeleton), 6))
    print(f"{apk}.map: {len(entries)} entries, {len(skeleton)} bytes of skeleton")


if __name__ == "__main__":
    for path in sys.argv[1:]:
        make_map(path)
