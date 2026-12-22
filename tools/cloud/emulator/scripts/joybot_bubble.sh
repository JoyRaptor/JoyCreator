# An answer that grows piece by piece along one line until it reaches Copy and Report: its bubble must grow so the icons
# stand under the words. Measured against a short answer's bubble, with a picture.
. "$HERE_LIB/lib_joybot.sh"
through_intro; settle 3
point_at "$LOCAL_AI"
serve short <<'J'
[{"text": "Short one."}]
J
ask "Please say it short"; said 25 >/dev/null; settle 2
# the long one last, measured as it stands: opening the chat again builds every bubble anew and hides the fault
serve grows <<'J'
[{"pieces": ["One moment. One moment. ", "One moment. ", "One moment. ", "First answer."]}]
J
ask "Please say it in pieces"; said 25 >/dev/null; settle 3; shot bubbles; vdump; cp /tmp/ui.xml "$OUT/ui_bubbles.xml"
python3 - <<'PY' | tee -a "$R"
import re, xml.etree.ElementTree as ET
h = {}
for n in ET.parse("/tmp/ui.xml").iter("node"):
    t = n.get("text") or ""
    a = list(map(int, re.findall(r"-?\d+", n.get("bounds", ""))))
    if t.strip().endswith("First answer."): h["long"] = a[3] - a[1]
    if t.strip() == "Short one.": h["short"] = a[3] - a[1]
if len(h) < 2: print("FAIL bubble: not both answers in view", h)
else: print("%s bubble: one full line %d px high, a short line %d px" % ("PASS" if 10 < h["long"] - h["short"] < 40 else "FAIL", h["long"], h["short"]))
PY
echo "script done"
