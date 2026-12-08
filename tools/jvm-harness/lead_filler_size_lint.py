"""STU-4 (Note 9 12-07): a single frame saved from past the first item came out 96x96, not the project's size.

Media3 sizes the whole output from the FIRST item it is given. In a single-frame export (SPEC_C_SINGLE_FRAME)
the clamp pass puts a black lead filler first so the covering item keeps its full-export clock. That filler is
a 16x16 image and carried no effects at all, so the saved frame came out at the filler's size (scaled up to the
encoder minimum), with the real picture squeezed into it.

Rule checked: emitLeadFillerIfNeeded gives the filler a canvas-size Presentation (outW x outH), and every call
passes the output size.
"""
import re
import sys

PATH = "app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java"


def main() -> int:
    src = open(PATH, encoding="utf-8").read()
    m = re.search(r"private void emitLeadFillerIfNeeded\(([^)]*)\)\s*\{(.*?)\n    \}", src, re.S)
    if not m:
        print("FAIL: emitLeadFillerIfNeeded not found (did the code move?)")
        return 1
    params, body = m.group(1), m.group(2)
    bad = []
    if "outW" not in params or "outH" not in params:
        bad.append("emitLeadFillerIfNeeded does not take the output size (outW, outH)")
    if not re.search(r"Presentation\.createForWidthAndHeight\(\s*outW\s*,\s*outH", body):
        bad.append("the lead filler has no outW x outH Presentation, so it sizes the saved frame (16x16 -> 96x96)")
    calls = re.findall(r"emitLeadFillerIfNeeded\(([^;]*)\);", src)
    for c in calls:
        if "outW" not in c or "outH" not in c:
            bad.append("a call does not pass the output size: emitLeadFillerIfNeeded(" + c + ")")
    if not calls:
        bad.append("no call to emitLeadFillerIfNeeded found")
    for b in bad:
        print("FAIL: " + b)
    if bad:
        return 1
    print(f"ok   the single-frame lead filler is canvas-sized ({len(calls)} calls pass outW x outH)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
