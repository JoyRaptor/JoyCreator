#!/usr/bin/env python3
"""Which classes of phone tests one part of a full emulator run takes, and in which order.

    shard_classes.py <part> <parts> [folder]      the classes of that part, whole names with commas between them

Every class of the folder with a @Test (the Store ones, which make the shop's pictures, are left out), sorted and dealt out in
turn. The HEAVY ones come last, each at the end of a part of its own: the emulator died after four of them on 12-30 (three in
one full run, where it took nine classes with it that had done nothing wrong).
Used by .github/workflows/avatar-emulator.yml. Test: tools/cloud/test_shard_classes.py
"""
import os
import sys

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


def deal(names, parts):
    """One list for each part. The heavy ones go to the parts from the last backwards: those have a light one less when it does not come out even."""
    light = [n for n in names if n not in HEAVY]
    out = [light[i::parts] for i in range(parts)]
    for i, n in enumerate(h for h in HEAVY if h in names):
        out[parts - 1 - i % parts].append(n)
    return out


def main(args):
    if len(args) not in (2, 3) or not all(a.isdigit() for a in args[:2]) or not int(args[0]) < int(args[1]):
        print(__doc__, file=sys.stderr)
        return 2
    print(",".join(PACKAGE + "." + n for n in deal(classes(args[2] if len(args) == 3 else FOLDER), int(args[1]))[int(args[0])]))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
