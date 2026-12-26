"""A reader and writer of Joy Portal messages made from CONTRACT.md only. It takes the fields from the tables of chapter 7; the
rules for values and messages were typed by hand from the prose. GUESS marks each place where the words did not settle it."""
import hashlib
import re
import struct


class Bad(Exception):
    pass


NUM = {"1": (1, False), "2": (2, False), "4": (4, False), "8": (8, False), "±2": (2, True), "±4": (4, True)}
OUTLAW = set(range(0x20)) | set(range(0x7F, 0xA0)) | {0x61C, 0x200E, 0x200F} | set(range(0x2028, 0x202F)) | set(
    range(0x2066, 0x206A))


class In:
    def __init__(self, b):
        self.b, self.i = b, 0

    def take(self, n):
        if self.i + n > len(self.b):
            raise Bad("short")
        self.i += n
        return self.b[self.i - n:self.i]

    def num(self, n, signed=False):
        return int.from_bytes(self.take(n), "big", signed=signed)


def text_ok(s):
    if any(ord(c) in OUTLAW for c in s):
        raise Bad("text")


def name_ok(s):
    n = len(s.encode())
    if n == 0 or n > 255 or any(c in '/\\:*?"<>|' for c in s) or s[-1] in ". ":
        raise Bad("name")
    text_ok(s)
    blanks = " \u00a0\u1680\u202f\u205f\u3000" + "".join(map(chr, range(0x2000, 0x200B)))
    stem = s.split(".")[0].rstrip(blanks).upper()  # GUESS: "capitals" is Unicode's
    if stem in ("CON", "PRN", "AUX", "NUL", "CONIN$", "CONOUT$", "CLOCK$") or re.fullmatch(
            "(COM|LPT)[0123456789¹²³]", stem):
        raise Bad("device")


class Words:
    def __init__(self, md):
        self.choices, self.records, self.kinds = {}, {}, {}
        for m in re.finditer(r"^\| (\w+) \| (\d+ \w+(?:, \d+ \w+)+) \|$", md, re.M):
            self.choices[m[1]] = {int(a): b for a, b in re.findall(r"(\d+) (\w+)", m[2])}
        part = md.split("### Records inside messages")[1].split("### The connection itself")[0]
        for m in re.finditer(r"^\| ([A-Z]\w+) \| (.+) \|$", part, re.M):
            if m[1] != "Record":
                self.records[m[1]] = self.fields(m[2])
        for m in re.finditer(r"^\| 0x(\w{4}) \| (\w+) \| (\w+) \| ([\w ]+) \| (\d+) \| (.+) \|$", md, re.M):
            f = [] if m[6].startswith("nothing") else self.fields(m[6])
            self.kinds[int(m[1], 16)] = dict(name=m[2], lane=m[3], needs=m[4], max=int(m[5]), fields=f)

    @staticmethod
    def fields(cell):
        out = []
        for f in re.split(r"\. ", cell + " ", maxsplit=1)[0].strip().rstrip(".").split(" · "):
            name, _, kind = f.partition(" ")
            out.append((name, kind.strip()))
        return out

    # ---- one value ----
    def get(self, r, t):
        if t in NUM:
            return r.num(*NUM[t])
        if t == "yes/no":
            v = r.num(1)
            if v > 1:
                raise Bad("yes/no")
            return bool(v)
        if t in ("id", "key"):
            return r.take(16 if t == "id" else 32)
        if t == "rights":
            return r.num(4) & 255  # a right we do not know is ignored
        if m := re.fullmatch(r"(\d+) bytes", t):  # GUESS: not in the table of values; read as raw bytes, no length
            return r.take(int(m[1]))
        if m := re.fullmatch(r"(private )?text ≤ (\d+)", t):
            n = r.num(2)
            if n > int(m[2]):
                raise Bad("long")
            try:
                s = r.take(n).decode("utf-8")
            except UnicodeDecodeError:
                raise Bad("utf8")
            if m[1]:
                if "\0" in s:
                    raise Bad("zero")
            else:
                text_ok(s)
            return s
        if t == "file name":
            n = r.num(2)
            if n > 255:
                raise Bad("long")
            try:
                s = r.take(n).decode("utf-8")
            except UnicodeDecodeError:
                raise Bad("utf8")
            name_ok(s)
            return s
        if t == "path":
            n = r.num(1)
            if n > 32:
                raise Bad("deep")
            p = [self.get(r, "file name") for _ in range(n)]
            if sum(len(x.encode()) for x in p) > 1024:
                raise Bad("long")
            return p
        if m := re.fullmatch(r"bytes ≤ (\d+)", t):
            n = r.num(4)
            if n > int(m[1]):
                raise Bad("long")
            return r.take(n)
        if m := re.fullmatch(r"up to (\d+) (.+)", t):
            n = r.num(2)
            if n > int(m[1]):
                raise Bad("many")
            return [self.get(r, m[2]) for _ in range(n)]
        if t.startswith("maybe "):
            return self.get(r, t[6:]) if self.get(r, "yes/no") else None
        if t in self.choices:
            v = r.num(1)
            if v not in self.choices[t]:
                if t == "DeviceKind":
                    return 4
                raise Bad("choice")
            return v
        if t in self.records:
            return self.rec_ok(t, {n: self.get(r, k) for n, k in self.records[t]})
        raise KeyError(t)

    def put(self, v, t):
        if t in NUM:
            return v.to_bytes(NUM[t][0], "big", signed=NUM[t][1])
        if t == "yes/no":
            return bytes([bool(v)])
        if t in ("id", "key") or re.fullmatch(r"\d+ bytes", t):
            return v
        if t == "rights":
            return v.to_bytes(4, "big")
        if "text ≤" in t and not t.startswith("maybe") or t == "file name":
            b = v.encode()
            return struct.pack(">H", len(b)) + b
        if t == "path":
            return bytes([len(v)]) + b"".join(self.put(x, "file name") for x in v)
        if t.startswith("bytes ≤"):
            return struct.pack(">I", len(v)) + v
        if m := re.fullmatch(r"up to (\d+) (.+)", t):
            return struct.pack(">H", len(v)) + b"".join(self.put(x, m[2]) for x in v)
        if t.startswith("maybe "):
            return b"\0" if v is None else b"\1" + self.put(v, t[6:])
        if t in self.choices:
            return bytes([v])
        return b"".join(self.put(v[n], k) for n, k in self.records[t])

    # ---- rules from the prose ----
    @staticmethod
    def rec_ok(t, v):
        if t == "ScreenShape" and (v["width"] < 1 or v["height"] < 1):
            raise Bad("size")
        if t == "Entry" and v["folder"] and v["size"]:
            raise Bad("folder size")
        if t == "Point":
            f = v["flags"]
            if (f > 63 or (not f & 1 and v["pressure"]) or abs(v["tilt_x"]) > 9000 or abs(v["tilt_y"]) > 9000  # GUESS f>63
                    or (not f & 16 and (v["tilt_x"] or v["tilt_y"])) or v["twist"] > 35999
                    or (not f & 32 and v["twist"])):
                raise Bad("point")
        return v

    def rules(self, k, v):
        def need(c, w):
            if not c:
                raise Bad(w)
        if k == "Hello":
            need(v["mark"] == b"JOYP", "mark")
        elif k in ("PointerMove", "Scroll"):
            need(abs(v["dx"]) <= 1048576 and abs(v["dy"]) <= 1048576, "far")
        elif k == "Key":
            need(4 <= v["usage"] <= 0xE7, "usage")
        elif k == "Volume":
            need(v["level"] <= 1000, "level")
        elif k == "Pen":
            p = v["points"]
            need(p, "none")
            need(all(a["at_us"] <= b["at_us"] for a, b in zip(p, p[1:])), "time")
            need(v["first"] + len(p) < 2 ** 64, "first")  # GUESS
        elif k == "Screens":
            need(v["screens"], "none")
        elif k == "ClipOffer":
            need(v["held_by"], "held")
            w = self.choices["ClipKind"][v["what"]]
            if w == "Text" and v["text"] is not None:
                b = v["text"].encode()
                need(v["size"] == len(b) and v["hash"] == hashlib.sha256(b).digest(), "text")
            if w != "Text":
                need(v["text"] is None, "text")
            if w == "Files":
                need(v["files"] and v["size"] == sum(e["size"] for e in v["files"]), "files")
                need(v["hash"] == self.files_hash(v), "hash")
            else:
                need(not v["files"] and not v["more"], "files")
        elif k == "SmallPicture":
            need(v["path"] and 16 <= v["side"] <= 1024, "side")
        elif k == "ReadFile":
            need(v["path"], "path")
            self.seen(v, need)
        elif k == "ClipWant":
            # "for a file as in ReadFile": a path means a file
            if v["path"]:
                self.seen(v, need)
            else:
                need(v["seen"] is None, "seen")
        elif k == "FileOffer":
            need(1 <= v["items"] <= 1000000, "items")
        elif k == "FileStart":
            need(v["path"] and not (v["folder"] and v["size"]), "start")
        elif k == "FileData":
            need(v["bytes"] and v["at"] + len(v["bytes"]) < 2 ** 64, "data")  # GUESS overflow
        elif k == "Piece":
            end = v["at"] + len(v["bytes"])
            need(end <= v["size"] and (not v["last"] or end == v["size"]), "piece")

    @staticmethod
    def seen(v, need):
        need(v["from"] == 0 or (v["seen"] is not None and v["from"] <= v["seen"]["size"]), "seen")

    def files_hash(self, v):
        return hashlib.sha256(b"joy portal clip files 1" + v["origin"] + self.put(v["files"], "up to 128 Entry")
                              + self.put(v["more"], "yes/no")).digest()

    # ---- a whole message ----
    def read(self, frame):
        if len(frame) < 14:
            raise Bad("head")
        kind, n, number = struct.unpack(">HIQ", frame[:14])
        k = self.kinds.get(kind)
        if not k:
            raise Bad("unknown kind")
        if n > k["max"]:
            raise Bad("too large")
        r = In(frame[14:])
        if len(r.b) != n:
            raise Bad("length")
        v = {f: self.get(r, t) for f, t in k["fields"]}
        if r.i != n:
            raise Bad("extra")
        self.rules(k["name"], v)
        return k["name"], number, v

    def write(self, name, number, v):
        kind, k = next((i, k) for i, k in self.kinds.items() if k["name"] == name)
        b = b"".join(self.put(v[f], t) for f, t in k["fields"])
        return struct.pack(">HIQ", kind, len(b), number) + b


def sha(*p):
    return hashlib.sha256(b"".join(p)).digest()


def commit(a, b, wa):
    return sha(b"joy portal pair commit 1", a, b, wa)


def number(a, b, wa, wb):
    return "%06d" % (int.from_bytes(sha(b"joy portal pair number 1", a, b, wa, wb)[:8], "big") % 1000000)


def attempt(a, b, wa, wb):
    return sha(b"joy portal pair attempt 1", a, b, wa, wb)


def pixel(x, w):
    return x * w >> 32


def middle(p, w):
    return (2 * p + 1) * 2147483648 // w
