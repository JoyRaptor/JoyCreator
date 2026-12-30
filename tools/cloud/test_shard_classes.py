#!/usr/bin/env python3
"""shard_classes.py: nothing lost, nothing twice, the heavy ones last. Exit 0 = all pass."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import shard_classes as s  # noqa: E402

bad = 0


def check(what, got, want):
    global bad
    ok = got == want
    bad += not ok
    print("%s   %s%s" % ("ok" if ok else "FAIL", what, "" if ok else ":\n       got  %r\n       want %r" % (got, want)))


real = s.classes(os.path.join(HERE, "..", "..", s.FOLDER))
check("every heavy class is still there under its name", [h for h in s.HEAVY if h not in real], [])
check("no shop pictures among them", [n for n in real if n.startswith("Store")], [])
for parts in (1, 2, 6):
    dealt = s.deal(real, parts)
    check("%d parts: every class once" % parts, sorted(n for p in dealt for n in p), real)
    check("%d parts: nothing light after a heavy one" % parts,
          [p for p in dealt if any(a in s.HEAVY and b not in s.HEAVY for a, b in zip(p, p[1:]))], [])
six = s.deal(real, 6)
check("6 parts: never two heavy ones in one", max(sum(n in s.HEAVY for n in p) for p in six), 1)
check("6 parts: as long as each other, but for one", max(map(len, six)) - min(map(len, six)) <= 1, True)
check("a heavy class that is gone is not asked for", s.deal(["A", "B", "MusicShareTest"], 2), [["A"], ["B", "MusicShareTest"]])
print("shard classes: %d failed" % bad)
sys.exit(1 if bad else 0)
