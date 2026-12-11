#!/usr/bin/env python3
"""Keyboard overlap check for the kbd_shell_* scripts (KBD-r).

usage: kbd_overlap.py <ui.xml> <dumpsys-window-windows.txt> <label> <faults-file> [selftest-plant]

Reads the keyboard's top edge from the window dump and the focused text box and the answer buttons from the
uiautomator tree. A box that is less than 60 % above the keyboard, or an answer button whose centre is under it, is a
FAULT (one line appended to <faults-file>, and printed). Prints one line per check, always starting with the label.
Keyboard in Android's full-screen typing view (its top in the upper third) is reported as EXTRACT, not judged.
"""
import re
import sys
import xml.etree.ElementTree as ET

BUTTONS = {"ok", "cancel", "save", "done", "rename", "delete", "create", "apply", "set", "confirm", "add", "reset",
           "yes", "no"}
TOUCH = re.compile(r"touchable region=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)")


def ime_frame(text):
    """(left, top, right, bottom) of the InputMethod window, or None."""
    blocks = re.split(r"\n\s*Window #\d+ ", "\n" + text)
    for b in blocks:
        head = b.split("\n", 1)[0]
        if "InputMethod" in head and "Window{" in head:
            # the InputMethod window's own frame is the whole screen; the keys are its touchable region
            # (run 48852908634: mFrame=[0,47][1080,2220], touchable region=SkRegion((0,1569,1080,2125)))
            m = TOUCH.search(b)
            if m:
                return tuple(int(v) for v in m.groups())
    return None


def bounds(n):
    v = list(map(int, re.findall(r"\d+", n.get("bounds", ""))))
    return v if len(v) == 4 else None


def main():
    ui, win, label, faults = sys.argv[1:5]
    plant = len(sys.argv) > 5 and sys.argv[5] == "plant"
    try:
        root = ET.parse(ui).getroot()
    except Exception as e:
        print(f"{label}: NO UI TREE ({e})")
        return
    text = open(win, errors="replace").read()
    frame = ime_frame(text)
    if frame is None and re.search(r"Window\{\w+ u0 InputMethod\}", text):
        # sideways the keyboard is Android's full-screen typing view: its window has no touchable region (run 48854486609)
        print(f"{label}: EXTRACT no touchable region (full-screen typing view, not judged)")
        return
    if frame is None:
        print(f"{label}: IME FRAME UNKNOWN (script cannot judge)")
        with open(faults + ".unknown", "a") as f:
            f.write(label + "\n")
        return
    top, bottom = frame[1], frame[3]
    if plant:  # self test: pretend the keyboard reaches up to just inside the focused box
        ys = [bounds(n)[1] for n in root.iter("node")
              if n.get("class", "").endswith(("EditText", "AutoCompleteTextView")) and n.get("focused") == "true" and bounds(n)]
        if ys:
            top = max(ys) + 5
    if top <= bottom * 0.3 and not plant:
        print(f"{label}: EXTRACT keyboard top={top} (full-screen typing view, not judged)")
        return
    out = []
    bad = []
    boxes = [n for n in root.iter("node") if n.get("class", "").endswith(("EditText", "AutoCompleteTextView"))]
    focused = [n for n in boxes if n.get("focused") == "true"]
    for n in focused:
        b = bounds(n)
        if not b or b[3] <= b[1]:
            continue
        seen = max(0, min(b[3], top) - b[1]) / (b[3] - b[1])
        out.append(f"box {b} {seen:.0%} above keyboard")
        if seen < 0.6:
            bad.append(f"box {b} only {seen:.0%} above the keyboard (top {top})")
    if not focused:
        out.append(f"no focused box ({len(boxes)} boxes on screen)")
    # the card around the focused box (its biggest ancestor under 70 % of the screen): every clickable row in it must
    # be above the keyboard too (run 48862589886: the box fitted, the "Rename Video" row under it sat under the keys)
    parent = {c: p for p in root.iter("node") for c in p}
    for n in focused:
        card, a = n, n
        while a in parent and parent[a].tag == "node":
            a = parent[a]
            ab = bounds(a)
            if not ab or (ab[3] - ab[1]) >= 0.7 * bottom:
                break
            card = a
        for d in card.iter("node"):
            if d is n or d.get("clickable") != "true":
                continue
            db = bounds(d)
            if not db or db[3] <= db[1] or db[3] <= 0:
                continue
            if (db[1] + db[3]) // 2 > top:
                t = (d.get("text") or d.get("content-desc") or d.get("resource-id") or "row")[:30]
                bad.append(f"row '{t}' {db} in the box's card is under the keyboard (top {top})")
    for n in root.iter("node"):
        if n.get("clickable") != "true":
            continue
        t = (n.get("text") or n.get("content-desc") or "").strip().lower()
        if t not in BUTTONS:
            continue
        b = bounds(n)
        if not b or b[3] <= 0 or b[2] <= b[0]:
            continue
        cy = (b[1] + b[3]) // 2
        if cy > top:
            bad.append(f"button '{t}' {b} under the keyboard (top {top})")
    verdict = "FAULT" if bad else "ok"
    print(f"{label}: {verdict} keyboard top={top}/{bottom}; " + "; ".join(out + bad))
    if bad:
        with open(faults, "a") as f:
            f.write(f"{label}: " + "; ".join(bad) + "\n")


main()
