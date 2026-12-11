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
        v = dict(cls=cls, id=(vid or "").split("/")[-1], box=(x0, y0, x0 + int(r) - int(l), y0 + int(b) - int(t)), vis=vis, depth=depth)
        out.append(v)
        stack.append((depth, x0, y0, vis))
    return out


def tab_peek(path, density, label="", min_dp=12):
    """An object drawer's header tab strip: ("PASS"|"FAIL", label, detail). PASS when at least two tabs show
    min_dp or more inside the strip, or every tab fits. Positions ignore the strip's scroll (a fresh drawer is at 0)."""
    vs = views(path)
    vis = [v for v in vs if v["vis"]]
    d = next((v["box"] for v in vis if v["cls"].endswith("tools.ObjectDrawer")), None)
    if d is None:
        return ("FAIL", label, "no drawer open")
    k = next((i for i, v in enumerate(vs) if v["vis"] and v["cls"] == "android.widget.HorizontalScrollView"
              and d[0] <= v["box"][0] and v["box"][2] <= d[2] and d[1] <= v["box"][1] and v["box"][3] <= d[1] + 120 * density), None)
    if k is None:
        return ("FAIL", label, "no tab strip in the drawer's header")
    strip, sd = vs[k]["box"], vs[k]["depth"]
    pills = []
    for v in vs[k + 1:]:
        if v["depth"] <= sd:
            break
        if v["vis"] and v["depth"] == sd + 4 and v["cls"] == "android.widget.LinearLayout":
            pills.append(v["box"])
    if not pills:   # indentation is 2 spaces per level in dumpsys; fall back to the row's direct children
        row = vs[k + 1]["depth"] if k + 1 < len(vs) else sd
        pills = [v["box"] for v in vs[k + 2:] if v["vis"] and v["depth"] == row + 2 and v["cls"] == "android.widget.LinearLayout"]
    shown = [max(0, min(b[2], strip[2]) - max(b[0], strip[0])) for b in pills]
    need = round(min_dp * density)
    n = sum(1 for w in shown if w >= need)
    detail = "strip %d px wide, %d tabs, visible px %s, %d show %ddp or more" % (strip[2] - strip[0], len(pills), shown, n, min_dp)
    ok = len(pills) <= 1 or n >= 2 or all(w >= b[2] - b[0] for w, b in zip(shown, pills))
    return ("PASS" if ok else "FAIL", label, detail)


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
