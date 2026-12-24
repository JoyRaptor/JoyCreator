# Joybot's answers at large text (1.3): Copy and the report flag keep to the corner BubbleText leaves free for them (56 dp),
# so the last word never runs into them. Answers of growing length put the last word right before the icons; look at them.
. "$HERE_LIB/lib_joybot.sh"
adb shell settings put system font_scale 1.3; settle 2
trap 'stop_srv; adb shell settings put system font_scale 1.0' EXIT
through_intro; settle 3
point_at "$LOCAL_AI"
i=0
for words in "One moment, I am here with the answer" "One moment, I am here with the answer to" "One moment, I am here with the answer to it" "One moment, I am here with the answer now, ok" "One moment, I am here with the answer today, ok"; do
    i=$((i+1))
    serve "len$i" <<< "[{\"text\": \"$words.\"}]"
    ask "Number $i please"; said 25 >/dev/null; settle 2
done
shot large_bubbles; vdump; cp /tmp/ui.xml "$OUT/ui_large.xml"
python3 - "$(adb shell wm density | tail -1 | grep -oE '[0-9]+')" <<'PY' | tee -a "$R"
import re, sys, xml.etree.ElementTree as ET
dp = int(sys.argv[1]) / 160
box = lambda n: list(map(int, re.findall(r"-?\d+", n.get("bounds", ""))))
nodes = list(ET.parse("/tmp/ui.xml").iter("node"))
said = [box(n) for n in nodes if re.match(r"One moment, I am here.*\.$", n.get("text") or "")]
flags = [box(n) for n in nodes if (n.get("text") or "") == "outlined_flag"]
reach = [(b[2] - f[0]) / dp for b in said for f in flags if b[1] <= (f[1] + f[3]) / 2 <= b[3] + 8 * dp]
if not reach: print("FAIL bubble large: no answer with its flag in view", len(said), len(flags))
else: print("%s bubble large: the flag reaches %.0f dp in from the edge, 56 kept free (%d answers)" % ("PASS" if max(reach) <= 56.5 else "FAIL", max(reach), len(reach)))
PY
echo "script done"
