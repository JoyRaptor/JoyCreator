"""Look over one screen's controls in a view dump (uiautomator's XML shape) for what a person would trip on.

room_faults.py <ui.xml> <width> <height> <density dpi> [name]
Prints one line per fault: NAMELESS (a button with no words, no hover label and none inside it), COVERED (two buttons
that are not one inside the other share more than a third of the smaller one), CLIPPED (a button partly off the screen),
TINY (under 24 dp either way), JOYBOT-COVERS (his button lies over another button). A list to look at, with the picture."""
import re
import sys
import xml.etree.ElementTree as ET


def box(n):
    a = list(map(int, re.findall(r"-?\d+", n.get("bounds", ""))))
    return tuple(a) if len(a) == 4 else (0, 0, 0, 0)


def words(n):
    return (n.get("text") or n.get("content-desc") or "").strip()


def any_words(n):
    return next((words(k) for k in n.iter("node") if words(k)), "")


def main():
    path, w, h, dpi = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
    dp = dpi / 160.0
    root = ET.parse(path).getroot()
    found, scrolled = [], {}

    def walk(n, chain, view, in_scroll):
        b = box(n)
        cls = n.get("class", "")
        seen = (max(b[0], view[0]), max(b[1], view[1]), min(b[2], view[2]), min(b[3], view[3]))
        if n.tag == "node" and n.get("clickable") == "true" and b[2] > b[0] and b[3] > b[1] and n.get("enabled") != "false":
            found.append((n, b, seen, chain, in_scroll))
        scrolls = in_scroll or n.get("scrollable") == "true" or "Scroll" in cls or "Recycler" in cls or "Pager" in cls
        for k in n:
            walk(k, chain + (n,), seen if n.tag == "node" else view, scrolls)

    walk(root, (), (0, 0, w, h), False)
    out = []

    def name(n, b):
        rid = (n.get("resource-id") or "").split("/")[-1]
        return "%s%s at %d,%d %dx%d dp" % (("“" + any_words(n)[:40] + "” ") if any_words(n) else "", rid or n.get("class", "").split(".")[-1],
                                          b[0], b[1], round((b[2] - b[0]) / dp), round((b[3] - b[1]) / dp))

    def area(b):
        return max(0, b[2] - b[0]) * max(0, b[3] - b[1])

    big = 0.45 * w * h

    def over(f, g):
        """g's page (its branch where the two part ways) is drawn later and fills most of the screen: f is behind it."""
        a, b = f[3] + (f[0],), g[3] + (g[0],)
        i = next((k for k in range(min(len(a), len(b))) if a[k] is not b[k]), None)
        if i is None or i == 0:
            return False
        kids = list(a[i - 1])
        return kids.index(b[i]) > kids.index(a[i]) and area(box(b[i])) >= big

    shown = [f for f in found if area(f[2]) > 0]
    shown = [f for f in shown if not any(over(f, g) for g in shown if g is not f)]
    for n, b, seen, chain, scr in shown:
        if not any_words(n) and area(b) < big:
            out.append("NAMELESS " + name(n, b))
        if min(b[2] - b[0], b[3] - b[1]) < 24 * dp:
            out.append("TINY " + name(n, b))
        if not scr and area(seen) < 0.9 * area(b) and area(b) < big:
            out.append("CLIPPED " + name(n, b))
    for i, (n, b, s, chain, _) in enumerate(shown):
        for n2, b2, s2, chain2, _ in shown[i + 1:]:
            if n in chain2 or n2 in chain or area(b) >= big or area(b2) >= big:
                continue
            both = (max(s[0], s2[0]), max(s[1], s2[1]), min(s[2], s2[2]), min(s[3], s2[3]))
            if both[2] <= both[0] or both[3] <= both[1]:
                continue
            if area(both) > min(area(s), area(s2)) / 3:
                bot = "joybot" in (any_words(n) + any_words(n2) + (n.get("resource-id") or "") + (n2.get("resource-id") or "")).lower()
                out.append(("JOYBOT-COVERS " if bot else "COVERED ") + name(n, b) + "  WITH  " + name(n2, b2))
    label = sys.argv[5] if len(sys.argv) > 5 else ""
    print("== %s: %d buttons, %d to look at" % (label, len(shown), len(out)))
    for o in out:
        print("   " + o)


if __name__ == "__main__":
    main()
