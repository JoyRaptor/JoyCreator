"""Read the app's view tree from `adb shell dumpsys activity top` (no idle wait, unlike uiautomator, which never
returns while something on screen keeps moving). Each view line carries its class, flags, its box relative to its
parent and, if it has one, its id; this turns those into screen boxes.

  python3 viewtree.py <dump.txt> box <id-or-class-suffix>   -> "x0 y0 x1 y1" of the first visible match, or nothing
  python3 viewtree.py <dump.txt> list                        -> every visible view with an id, one per line
"""
import re
import sys

LINE = re.compile(r"^(\s*)([\w.$]+)\{[0-9a-f]+ (\S{9}) \S{8} (-?\d+),(-?\d+)-(-?\d+),(-?\d+)(?: #[0-9a-f]+ ([^\s}]+))?")


def views(path):
    out, stack, started = [], [], False
    for raw in open(path, encoding="utf-8", errors="replace"):
        if "View Hierarchy:" in raw:
            started, stack = True, []
            out = []          # the last activity's tree wins (top is printed last)
            continue
        if not started:
            continue
        m = LINE.match(raw)
        if not m:
            continue
        ind, cls, flags, l, t, r, b, vid = m.groups()
        depth = len(ind)
        while stack and stack[-1][0] >= depth:
            stack.pop()
        px, py, pvis = (stack[-1][1], stack[-1][2], stack[-1][3]) if stack else (0, 0, True)
        x0, y0 = px + int(l), py + int(t)
        vis = pvis and flags[0] == "V"
        v = dict(cls=cls, id=(vid or "").split("/")[-1], box=(x0, y0, x0 + int(r) - int(l), y0 + int(b) - int(t)), vis=vis)
        out.append(v)
        stack.append((depth, x0, y0, vis))
    return out


def main():
    path, cmd = sys.argv[1], sys.argv[2]
    vs = views(path)
    if cmd == "box":
        key = sys.argv[3]
        for v in vs:
            if v["vis"] and (v["id"] == key or v["cls"].endswith(key)):
                x0, y0, x1, y1 = v["box"]
                if x1 > x0 and y1 > y0:
                    print(x0, y0, x1, y1)
                    return
    elif cmd == "list":
        for v in vs:
            if v["vis"] and v["id"]:
                print(v["id"], v["cls"].split(".")[-1], *v["box"])


if __name__ == "__main__":
    main()
