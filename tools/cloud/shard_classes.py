#!/usr/bin/env python3
"""Which classes of phone tests one part of a full emulator run takes, and in which order.

    shard_classes.py <part> <parts> [folder]      the classes of that part, whole names with commas between them

Every class of the folder with a @Test (the Store ones, which make the shop's pictures, are left out), dealt out so that every
part takes about as long: the longest first, each to the part with the least to do so far. The minutes are in class-minutes.txt
beside this file; a class that is not in it counts as an average one, and without the file they all do. The HEAVY ones come last, each at the end of a part of its own: the emulator died after four of them on 12-30 (three in
one full run, where it took nine classes with it that had done nothing wrong).
Within a part the light ones go by name, but each night they begin a third further on: when parts ended early, the same names at the
end of the alphabet were lost night after night (12-30 to 12-31).
Used by .github/workflows/avatar-emulator.yml. Test: tools/cloud/test_shard_classes.py
"""
import os
import re
import sys
import time

PACKAGE = "cc.joycreator.avatar.emu"
FOLDER = os.path.join("app", "src", "androidTest", "java", *PACKAGE.split("."))
# They end with a room open that the graphics chip draws, which the emulator does in software; most of them make whole films too.
HEAVY = ("EveryMusicRoomTest", "JoybotBadgeMusicScapeTest", "MusicScapeFilmTest", "MusicShareTest", "ShareInterruptedTest")


def classes(folder):
    names = []
    for f in sorted(os.listdir(folder)):
        if f.endswith(".java") and not f.startswith("Store"):
            with open(os.path.join(folder, f), encoding="utf-8", errors="replace") as t:
                if "@Test" in t.read():
                    names.append(f[:-len(".java")])
    return sorted(names)


def minutes(path):
    """{class: minutes}. A line that is not a name and a number is left out: a slip in the table must not stop a run."""
    out = {}
    if os.path.isfile(path):
        with open(path, encoding="utf-8") as t:
            for line in t:
                w = line.split("#")[0].split()
                if len(w) == 2 and re.fullmatch(r"\d+(\.\d+)?", w[1]):
                    out[w[0]] = float(w[1])
    return out


def costs(names, table):
    known = [table[n] for n in names if n in table]
    average = sum(known) / len(known) if known else 1.0
    return {n: table.get(n, average) for n in names}


def deal(names, parts, table=None, night=0):
    """One list for each part, the heavy ones at the ends of different parts (from the last backwards)."""
    cost = costs(names, table or {})
    heavy = [[] for _ in range(parts)]
    for i, n in enumerate(h for h in HEAVY if h in names):
        heavy[parts - 1 - i % parts].append(n)
    light = [[] for _ in range(parts)]
    load = [sum(cost[n] for n in h) for h in heavy]
    for n in sorted((n for n in names if n not in HEAVY), key=lambda n: (-cost[n], n)):
        i = min(range(parts), key=lambda i: (round(load[i], 6), i))
        light[i].append(n)
        load[i] += cost[n]
    turned = [a[k:] + a[:k] for a in map(sorted, light) for k in [night % 3 * len(a) // 3]]
    return [a + b for a, b in zip(turned, heavy)]


def main(args):
    if len(args) not in (2, 3) or not all(a.isdigit() for a in args[:2]) or not int(args[0]) < int(args[1]):
        print(__doc__, file=sys.stderr)
        return 2
    names = classes(args[2] if len(args) == 3 else FOLDER)
    table = minutes(os.path.join(os.path.dirname(os.path.abspath(__file__)), "class-minutes.txt"))
    mine = deal(names, int(args[1]), table, int(time.time() // 86400))[int(args[0])]
    if table:
        cost = costs(names, table)
        print("part %s of %s: about %.0f minutes, by class-minutes.txt" % (args[0], args[1], sum(cost[n] for n in mine)), file=sys.stderr)
    else:
        print("no class-minutes.txt beside this script: every class counts the same", file=sys.stderr)
    print(",".join(PACKAGE + "." + n for n in mine))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
