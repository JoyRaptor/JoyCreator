import hashlib
import pathlib
import sys

# python -B try_words.py [where to write cases.txt]
ROOT = str(pathlib.Path(__file__).resolve().parents[2])
import words as w

W = w.Words(open(ROOT + r"\CONTRACT.md", encoding="utf-8").read())
print("kinds", len(W.kinds), "records", len(W.records), "choices", len(W.choices))
frames, eq = {}, {}
for line in open(ROOT + r"\vectors\v1.txt", encoding="utf-8"):
    p = line.split()
    if p[0] == "=":
        eq[p[1]] = p[2]
    elif p[0] != "#":
        frames[p[1]] = (int(p[0], 16), bytes.fromhex(p[2]))

wrong = 0


def say(ok, what):
    global wrong
    if not ok:
        wrong += 1
        print("WRONG", what)


# 1. read all, write all back
for name, (kind, f) in frames.items():
    try:
        n, num, v = W.read(f)
        say((n, num) == (name, 1), name)
        say(W.write(n, num, v) == f, name + " written back")
    except w.Bad as e:
        say(False, f"{name} refused: {e}")
print("read and written back:", len(frames))

# 2. written from meaning, not from what was read
I, D = b"\x11" * 16, b"\x22" * 32
A, B, wa, wb = (bytes([x]) * 32 for x in (10, 11, 1, 2))
made = dict(
    Hello=dict(mark=b"JOYP", major=1, minor=0, device=1, name="Studio"),
    HelloBack=dict(major=1, minor=0, you_may=8),
    YouMay=dict(rights=255),
    PairAsk=dict(major=1, minor=0, device=2, name="Phone", commit=w.commit(A, B, wa)),
    PairWord=dict(major=1, minor=0, device=1, name="Studio", word=wb),
    PairShow=dict(word=wa),
    PairYes=dict(attempt=w.attempt(A, B, wa, wb)),
    PairNo=dict(why=1),
    Key=dict(usage=4, down=True),
    Type=dict(text="grüße\n"),
    LetGo={},
    HaveLetGo=dict(stream=1),
    PenGone=dict(stream=1, points=2),
    Pen=dict(stream=1, first=0, screen=0, points=[
        dict(at_us=0, x=2 ** 31, y=2 ** 30, pressure=0, tilt_x=-1250, tilt_y=3075, twist=0, flags=16),
        dict(at_us=4000, x=2 ** 31, y=2 ** 30, pressure=30000, tilt_x=-1250, tilt_y=3075, twist=0, flags=19)]),
    ClipOffer=dict(clip=I, origin=D, age_ms=1500, what=1, size=5, hash=hashlib.sha256(b"hello").digest(), held_by=[D],
                   text="hello", files=[], more=False),
)
for n, v in made.items():
    say(W.write(n, 1, v) == frames[n][1], n + " made from its meaning")
print("made from meaning:", len(made))

# 3. worked examples
say(w.commit(A, B, wa).hex() == eq["pair-commit"], "commit")
say(w.number(A, B, wa, wb) == eq["pair-number"], "number")
say(w.attempt(A, B, wa, wb).hex() == eq["pair-attempt"], "attempt")
for k, v in eq.items():
    if k.startswith("pixel"):
        p = k.split("-")
        say(w.pixel(int(p[2]), int(p[4])) == int(v), k)
for width in (1, 3, 1920, 2736, 4500, 65535):
    say(all(w.pixel(w.middle(p, width), width) == p for p in range(width)), f"middle of pixel, {width}")
body = bytes.fromhex(eq["clip-files-body"])
n, _, v = W.read((0x240).to_bytes(2, "big") + len(body).to_bytes(4, "big") + b"\0" * 7 + b"\1" + body)
say(W.files_hash(v).hex() == eq["clip-files-hash"], "files hash")
print("clip of files:", v["files"], v["more"], v["size"])

# 4. what must be refused
total = 0
for line in open(ROOT + r"\vectors\v1-refused.txt", encoding="utf-8"):
    if line[0] == "#":
        continue
    total += 1
    k, name, body, why = line.rstrip("\n").split(" ", 3)
    b = bytes.fromhex(body)
    try:
        W.read(bytes.fromhex(k) + len(b).to_bytes(4, "big") + b"\0" * 7 + b"\1" + b)
        say(False, f"accepted: {name}: {why}")
    except w.Bad:
        pass
print("refused list:", total, "| wrong in all:", wrong)

# 5. questions for the Rust code: my verdicts on cases that the vectors do not cover
if len(sys.argv) > 1:
    clip = made["ClipOffer"]
    E = lambda n, f, s: dict(name=n, folder=f, size=s, changed_ms=1)
    P = made["Pen"]["points"][0]

    def files(fs, more=False, **kw):
        v = dict(clip, what=3, text=None, files=fs, more=more, size=sum(e["size"] for e in fs), origin=A, held_by=[A])
        v.update(kw)
        if "hash" not in kw:
            v["hash"] = W.files_hash(v)
        return v
    names = ["CON\u00a0.txt", "CON\u3000", "con\u0131n$", "COM\u00b9 .x", "a\u200bb", "\u00a0", " a", "a\ufeff", "COM\u2074",
             "CONIN$.txt", "CLOCK$", "LPT0", "a\u00a0", "e\u0301", "\ue000", "x\u180e", "NUL . .txt", ".x", "COM10", "x..y"]
    cases = [("FileOffer", dict(req=I, name=n, items=1, bytes=1)) for n in names]
    cases += [("Hello", dict(made["Hello"], name="")), ("Hello", dict(made["Hello"], device=9)),
              ("Hello", dict(made["Hello"], name="a\u200bb")), ("HelloBack", dict(major=1, minor=0, you_may=0x1FF)),
              ("HelloBack", dict(major=1, minor=9, you_may=8)), ("Type", dict(text="")),
              ("Type", dict(text="\x1b\u202e")), ("HaveLetGo", dict(stream=None)),
              ("Pen", dict(made["Pen"], first=2 ** 64 - 2)), ("Pen", dict(made["Pen"], first=2 ** 64 - 1)),
              ("Pen", dict(made["Pen"], points=[dict(P, tilt_x=9000, tilt_y=-9000)])),
              ("Pen", dict(made["Pen"], points=[dict(P, flags=48, twist=35999)])),
              ("Pen", dict(made["Pen"], points=[dict(P, flags=48, twist=36000)])),
              ("Pen", dict(made["Pen"], points=[dict(P, flags=17)])),
              ("Pen", dict(made["Pen"], points=[dict(P, flags=24)])),
              ("Pen", dict(made["Pen"], points=[P] * 64)), ("Pen", dict(made["Pen"], points=[P] * 65)),
              ("Pen", dict(made["Pen"], points=[dict(P, at_us=5)] * 2)),
              ("ClipOffer", dict(clip, text=None)), ("ClipOffer", dict(clip, text=None, size=2 ** 64 - 1)),
              ("ClipOffer", dict(clip, text="", size=0, hash=hashlib.sha256(b"").digest())),
              ("ClipOffer", dict(clip, text=None, what=2)), ("ClipOffer", dict(clip, held_by=[B])),
              ("ClipOffer", dict(clip, held_by=[D] * 32)), ("ClipOffer", dict(clip, held_by=[D] * 33)),
              ("ClipOffer", files([E("a", False, 3), E("b", True, 0)])),
              ("ClipOffer", files([E("a", False, 3)], True)), ("ClipOffer", files([E("a", False, 3), E("a", False, 3)])),
              ("ClipOffer", files([E("a", False, 3)], size=4)),
              ("ClipOffer", files([E("a", False, 3)], hash=b"\0" * 32)),
              ("ClipOffer", files([E("x%03d" % i, False, 1) for i in range(128)], True)),
              ("ClipOffer", files([E("x" * 252 + "%03d" % i, False, 1) for i in range(128)], True, held_by=[A] * 32)),
              ("ClipOffer", files([E("a", False, 3)], text="hi")),
              ("ClipHeld", dict(clip=I, held_by=[]))]
    with open(sys.argv[1], "w", encoding="ascii") as out:
        for n, v in cases:
            f = W.write(n, 1, v)
            try:
                W.read(f)
                mine = "yes"
            except w.Bad as e:
                mine = "no"
            out.write(f"{f[:2].hex()} {f[14:].hex() or '-'} {mine} {n}:{str(v.get('name', v.get('text')))!a:.40}\n"
                      .replace("' ", "'_"))
    print("cases for Rust:", len(cases))
