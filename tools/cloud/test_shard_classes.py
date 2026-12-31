#!/usr/bin/env python3
"""shard_classes.py: nothing lost, nothing twice, the heavy ones last, the parts about as long as each other. Exit 0 = all pass."""
import os
import sys
import tempfile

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
table = s.minutes(os.path.join(HERE, "class-minutes.txt"))
check("the table has minutes for most of them", sum(n in table for n in real) * 2 > len(real), True)
for parts in (1, 2, 8):
    dealt = s.deal(real, parts, table)
    check("%d parts: every class once" % parts, sorted(n for p in dealt for n in p), real)
    check("%d parts: nothing light after a heavy one" % parts,
          [p for p in dealt if any(a in s.HEAVY and b not in s.HEAVY for a, b in zip(p, p[1:]))], [])
eight = s.deal(real, 8, table)
cost = s.costs(real, table)
load = [sum(cost[n] for n in p) for p in eight]
check("8 parts: never two heavy ones in one", max(sum(n in s.HEAVY for n in p) for p in eight), 1)
check("8 parts: no further apart than the longest class", max(load) - min(load) <= max(cost.values()), True)
import class_result  # noqa: E402
check("the folder's own count finds the same classes", class_result.source(os.path.join(HERE, "..", "..", s.FOLDER)), [s.PACKAGE + "." + n for n in real])
first = set()
for night in (1, 2, 3):
    turned = s.deal(real, 8, table, night)
    check("night %d: the same parts, the heavy ones still last" % night, [(sorted(p), p[-1]) if p[-1] in s.HEAVY else sorted(p) for p in turned],
          [(sorted(p), p[-1]) if p[-1] in s.HEAVY else sorted(p) for p in eight])
    first.update(n for p in turned for n in p[:len(p) // 3 + 1])
check("in three nights every light one stood in the first third", sorted(set(real) - set(s.HEAVY) - first), [])
check("dealt the same every time", s.deal(list(reversed(real)), 8, table), eight)
plain = s.deal(real, 8)
check("without a table: as many in each, but for one", max(map(len, plain)) - min(map(len, plain)) <= 1, True)
check("one long class against three short ones", s.deal(["A", "B", "C", "D"], 2, {"A": 9, "B": 3, "C": 3, "D": 3}), [["A"], ["B", "C", "D"]])
check("a class without minutes counts as an average one", s.costs(["A", "B", "New"], {"A": 2, "B": 4, "Gone": 90}), {"A": 2, "B": 4, "New": 3})
with tempfile.TemporaryDirectory() as d:
    f = os.path.join(d, "m.txt")
    with open(f, "w", encoding="utf-8") as t:
        t.write("# words\nA 2.5\nB soon\n\nC 1 # why\nD -3\nE\n")
    check("the table's lines, and a slip in one is left out", s.minutes(f), {"A": 2.5, "C": 1.0})
    check("no table, no minutes", s.minutes(os.path.join(d, "none.txt")), {})
check("a heavy class that is gone is not asked for", s.deal(["A", "B", "MusicShareTest"], 2), [["A", "B"], ["MusicShareTest"]])
print("shard classes: %d failed" % bad)
sys.exit(1 if bad else 0)
