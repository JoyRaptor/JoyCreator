"""Looks at an Android library file (.aar) with ffmpeg in it, without running it: sizes, SHA-256, the 16 KB page check,
the licence line FFmpeg writes into itself, and whether x264 is inside. With the folder FFmpeg was built in, also how
it was configured and every encoder, decoder, filter, muxer and demuxer in it.

    python3 -I tools/ffmpegkitnext/check_aar.py <file.aar> [arm64-v8a|x86-64 [FFmpeg's folder]]

Ends with 1 when a 64-bit library fails the page check, when the licence line or x264 is missing, when the named
processor is not the only one in the file, or when a list cannot be read. Plain Python, nothing to install.
"""
import hashlib
import os
import re
import struct
import sys
import textwrap
import zipfile

PAGE = 16384
ABI = {"arm64-v8a": ("arm64-v8a", 183), "x86-64": ("x86_64", 62)}
PT_LOAD, PT_GNU_RELRO = 1, 0x6474E552


def segments(data):
    """(machine, [(type, vaddr, memsz, align)]) of a 64-bit little-endian ELF file; None for a 32-bit one."""
    if data[:4] != b"\x7fELF":
        raise ValueError("not a library")
    if data[4] != 2 or data[5] != 1:
        return None
    machine = struct.unpack_from("<H", data, 18)[0]
    at = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    out = []
    for i in range(count):
        kind, _, _, vaddr, _, _, memsz, align = struct.unpack_from("<IIQQQQQQ", data, at + i * size)
        out.append((kind, vaddr, memsz, align))
    return machine, out


def pages(data):
    """What is wrong with this library on a phone with 16 KB pages, or []."""
    wrong = []
    _, parts = segments(data)
    loads = [p for p in parts if p[0] == PT_LOAD]
    if not loads:
        wrong.append("nothing to load")
    for _, _, _, align in loads:
        if align < PAGE or align % PAGE:
            wrong.append("load alignment %d" % align)
            break
    for kind, vaddr, memsz, _ in parts:
        # RELRO is made read-only after loading, in whole pages: it must end on a page, or fill the rest of its load
        # segment, so that nothing writable shares its last page (developer.android.com/guide/practices/page-sizes).
        end = vaddr + memsz
        if kind == PT_GNU_RELRO and end % PAGE and not any(v <= vaddr and v + m == end for _, v, m, _ in loads):
            wrong.append("writable data shares RELRO's last page (0x%x)" % end)
    return wrong


def configured_with(folder):
    """The options FFmpeg was configured with, as its configure wrote them into config.h."""
    with open(os.path.join(folder, "config.h"), encoding="utf-8") as f:
        m = re.search(r'^#define FFMPEG_CONFIGURATION "(.*)"$', f.read(), re.M)
    return re.sub(r"\\(.)", r"\1", m.group(1)) if m else ""


KINDS = ("encoder", "decoder", "filter", "muxer", "demuxer")
# configure puts these into every build, without a line in config_components.h
ALWAYS = {"filter": ["abuffer", "abuffersink", "buffer", "buffersink"]}


def components(folder):
    """{kind: names} of what is switched on in config_components.h, which configure wrote and the build was made from."""
    with open(os.path.join(folder, "config_components.h"), encoding="utf-8") as f:
        on = re.findall(r"^#define CONFIG_(\w+)_(ENCODER|DECODER|FILTER|MUXER|DEMUXER) 1$", f.read(), re.M)
    return {k: sorted([n.lower() for n, kind in on if kind == k.upper()] + (ALWAYS.get(k, []) if on else [])) for k in KINDS}


def print_lists(folder, libraries):
    """Prints how FFmpeg was configured and its lists; returns what is wrong."""
    options, lists = configured_with(folder), components(folder)
    print("\nFFmpeg's configuration, from config.h as its configure wrote it:")
    print(textwrap.fill(options, 118, initial_indent="  ", subsequent_indent="  ", break_long_words=False, break_on_hyphens=False))
    same = bool(options) and any(options.encode() in data for data in libraries)
    print("The same text is inside the packed library, so these files belong to it: %s" % ("yes" if same else "NOT FOUND"))
    print("""
What is in it. The library cannot be run on this machine, so the lists are not asked from it: they come from
config_components.h, which FFmpeg's configure wrote for this build (every line that ends with 1). The names are
configure's; a few differ from what a running ffmpeg calls them. Filters: abuffer, abuffersink, buffer and buffersink
are always built in and added here.""")
    for kind in KINDS:
        print("\n%ss (%d):" % (kind.capitalize(), len(lists[kind])))
        print(textwrap.fill(" ".join(lists[kind]) or "NONE FOUND", 118, initial_indent="  ", subsequent_indent="  ", break_on_hyphens=False))
    bad = ["no %ss in the list" % k for k in KINDS if not lists[k]]
    if not options:
        bad.append("no configuration in config.h")
    if "libx264" not in lists["encoder"]:
        bad.append("libx264 is not among the encoders")
    return bad


def main(path, arch=None, folder=None):
    bad = []
    raw = open(path, "rb").read()
    print("File:     %s" % path.replace("\\", "/").rsplit("/", 1)[-1])
    print("Size:     %s bytes" % format(len(raw), ","))
    print("SHA-256:  %s" % hashlib.sha256(raw).hexdigest())
    licences, x264, configured = set(), set(), False
    found, hashes, contents = set(), [], []
    with zipfile.ZipFile(path) as z:
        libs = sorted((i for i in z.infolist() if i.filename.endswith(".so")), key=lambda i: i.filename)
        print("\n%-44s %12s %12s  %-14s  16 KB pages" % ("library", "unpacked", "packed", "load alignment"))
        for i in libs:
            data = z.read(i)
            abi, name = i.filename.split("/")[-2:]
            found.add(abi)
            contents.append(data)
            hashes.append((abi + "/" + name, hashlib.sha256(data).hexdigest()))
            shape = segments(data)
            aligned = "-" if shape is None else ", ".join(str(a) for a in sorted({p[3] for p in shape[1] if p[0] == PT_LOAD}))
            if shape is None:
                verdict = "32 bit, does not apply"
            else:
                wrong = pages(data)
                verdict = "ok" if not wrong else "FAILS: " + "; ".join(wrong)
                if wrong:
                    bad.append("%s/%s: %s" % (abi, name, verdict))
                want = {a: m for a, m in ABI.values()}.get(abi)
                if want and shape[0] != want:
                    bad.append("%s/%s is for another processor (%d)" % (abi, name, shape[0]))
            print("%-44s %12s %12s  %-14s  %s" % (abi + "/" + name, format(i.file_size, ","), format(i.compress_size, ","), aligned, verdict))
            for m in re.finditer(rb"(?:nonfree and unredistributable|L?GPL version [0-9.]+ or later)", data):
                licences.add("%s: %s" % (name, m.group().decode()))
            m = re.search(rb"x264 - core \d+[^\0]{0,40}|H\.264/MPEG-4 AVC codec - Copy\w+ [0-9-]+", data)
            if m:
                x264.add("%s: %s" % (name, m.group().decode("latin1")))
            configured |= b"--enable-gpl" in data
        for abi in sorted(found):
            mine = [i for i in libs if "/%s/" % abi in i.filename]
            print("%-44s %12s %12s" % ("%s, all %d" % (abi, len(mine)), format(sum(i.file_size for i in mine), ","),
                                       format(sum(i.compress_size for i in mine), ",")))
        print("\nSHA-256 of each library, unpacked:")
        for name, digest in hashes:
            print("  %s  %s" % (digest, name))
        print("\nLicence texts in it: %s" % (", ".join(sorted(n.rsplit("/", 1)[-1] for n in z.namelist() if n.startswith("res/raw/") and not n.endswith("/"))) or "none"))
    print("Licence line:        %s" % ("; ".join(sorted(licences)) or "NOT FOUND"))
    print("x264:                %s" % ("; ".join(sorted(x264)) or "NOT FOUND"))
    print("Built with --enable-gpl written in it: %s" % ("yes" if configured else "no"))
    if not libs:
        bad.append("no library in it")
    if not licences:
        bad.append("no licence line")
    if any("nonfree" in l for l in licences):
        bad.append("NONFREE: must not be given to anyone")
    if not x264:
        bad.append("x264 is not in it")
    if arch and found != {ABI[arch][0]}:
        bad.append("wanted only %s, found %s" % (ABI[arch][0], ", ".join(sorted(found)) or "nothing"))
    if folder:
        bad += print_lists(folder, contents)
    print("\n" + ("ALL CHECKS PASS" if not bad else "FAILS:\n  " + "\n  ".join(bad)))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:4]))
