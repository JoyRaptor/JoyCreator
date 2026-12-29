"""SpriteLab's film strip runs left to right in every language, as its time bar and Studio's timeline do.

  python tools/cloud/emulator/strip_order.py <access dump of SpriteLab, e.g. access/010_spritelab.xml>

Reads where the frames "cell 0", "cell 1"... stand. Before 12-25 the strip ran right to left in Arabic, over a bar that did not."""
import re
import sys
import xml.etree.ElementTree as ET

at = {}
for n in ET.parse(sys.argv[1]).iter():
    m = re.fullmatch(r"cell (\d+)", n.get("text") or "")
    b = re.findall(r"-?\d+", n.get("bounds") or "")
    if m and len(b) == 4 and int(b[2]) > int(b[0]):
        at.setdefault(int(m.group(1)), int(b[0]))
xs = [at[k] for k in sorted(at)]
ok = len(xs) >= 3 and xs == sorted(xs) and len(set(xs)) == len(xs)
print("%s SpriteLab's film strip runs left to right: frames start at %s" % ("PASS" if ok else "FAIL", xs))
sys.exit(not ok)
