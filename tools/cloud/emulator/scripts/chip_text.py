"""The Move tab's line-up chip text ("To <name> ›" or "Nothing to line up with") from a uiautomator dump.
   python3 chip_text.py <ui.xml> <emulator dir>"""
import re
import sys

sys.path.insert(0, sys.argv[2])
import uia  # noqa: E402

for n in uia.nodes(sys.argv[1]):
    t = n["text"]
    if re.match(r"To .+", t) or t.startswith("Nothing to line up"):
        print(t)
        break
