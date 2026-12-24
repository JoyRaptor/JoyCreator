"""List the controls a person can press that have no name: python3 words_audit.py ui.xml <screen> <package>

A control is named when it, or anything inside it, has text or a content description. Android's own windows are skipped."""
import re
import sys
import xml.etree.ElementTree as ET


def named(n):
    return any((d.get("text") or "").strip() or (d.get("content-desc") or "").strip() for d in n.iter("node"))


try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    print(sys.argv[2], "NO SCREEN DUMP")
    sys.exit(0)
for n in root.iter("node"):
    if n.get("package") != sys.argv[3] or not ({"true"} & {n.get("clickable"), n.get("long-clickable"), n.get("checkable")}) or named(n):
        continue
    b = [int(x) for x in re.findall(r"-?\d+", n.get("bounds", ""))]
    if len(b) != 4 or b[2] - b[0] < 8 or b[3] - b[1] < 8:
        continue
    print(sys.argv[2], n.get("resource-id", "").split("/")[-1] or "(no id)", n.get("class", "").split(".")[-1], n.get("bounds"))
