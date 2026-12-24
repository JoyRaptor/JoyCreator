"""A pair of taps is timed by when the finger lifted (the event's own time), never by when the app got round to it.

The first tap of a pair does work (selects, seeks, rebuilds a tool row); timed by a clock read in the handler, that work is
taken out of the 320 ms and the double-tap is lost on a slow phone. Found four times by hand (film clips, sprites, captions,
layer tapes), so it is checked now: a `now` compared with a tap window must not come from uptimeMillis or currentTimeMillis.
A plain click has no event time; those places are listed.
"""
import pathlib, re, sys
ALLOWED = {("FaditorEditorActivity.java", "LINK_DOUBLE_TAP_MS"): "a button's click listener: Android gives it no event"}
PAIR = re.compile(r"\b(\w+) - (last\w*Tap\w*|\w*LastTap\w*)\s*<=?\s*(\w+)")
root = pathlib.Path("app/src/main/java/com/fadcam/ui/faditor")
bad = seen = 0
for f in sorted(root.rglob("*.java")):
    t = f.read_text(encoding="utf-8")
    for m in PAIR.finditer(t):
        seen += 1
        sets = list(re.finditer(r"\blong " + m[1] + r"\s*=([^;]*);", t[:m.start()]))
        if not sets: print(f"FAIL {f.name}: where does {m[1]} come from?"); bad += 1; continue
        src = sets[-1][1]
        # a fallback for "no event yet" beside an event time is fine
        if re.search(r"uptimeMillis|currentTimeMillis|elapsedRealtime", src) and "EventTime" not in src and (f.name, m[3]) not in ALLOWED:
            print(f"FAIL {f.name}:{t.count(chr(10), 0, m.start()) + 1}: a pair of taps timed by the handler's clock"); bad += 1
lgc = (root / "layers/LayerGestureController.java").read_text(encoding="utf-8")
if "long now = liftedAtMs;" in lgc:
    view = (root / "timeline/EditorTimelineView.java").read_text(encoding="utf-8")
    for m in re.finditer(r"onRowBodyUp\(([^;]*)\);", view):
        if m[1].strip() != "false" and "EventTime" not in m[1]:
            print(f"FAIL EditorTimelineView: onRowBodyUp({' '.join(m[1].split())}) does not say when the finger lifted"); bad += 1
if seen < 8: print(f"FAIL only {seen} pairs found: the search went blind"); bad += 1
print(f"double-tap clock lint: {seen} pairs, {bad} wrong")
sys.exit(1 if bad else 0)
