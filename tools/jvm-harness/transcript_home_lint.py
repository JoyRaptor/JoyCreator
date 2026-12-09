"""Transcript search squeezed to a sliver on a phone held sideways (12-08, keyboard sweep; emulator: 85 x 219 dp).

Cause: the transcript drawer is a child of player_container, and sideways the preview pops out into its floating
window (PreviewPipController) taking the whole container, drawer included, so the drawer was cut down to the window.

Rules checked:
  - TranscriptPanelHome lifts the drawer into the root frame while the preview is popped out, full height on the
    right, and puts it back in its own place (same index, same params) when the preview is inline;
  - the editor places it when the drawer opens, when it has finished closing, and whenever the preview pops out or
    comes back (onPreviewStationChanged);
  - the place depends on both "drawer open" and "preview popped out".
"""
import sys

HOME = "app/src/main/java/com/fadcam/ui/faditor/transcript/TranscriptPanelHome.java"
EDITOR = "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java"


def read(p):
    try:
        return open(p, encoding="utf-8").read()
    except OSError:
        return ""


def body_of(src, signature):
    i = src.find(signature)
    if i < 0:
        return ""
    j = src.find("{", i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == "{":
            depth += 1
        elif src[k] == "}":
            depth -= 1
            if depth == 0:
                return src[j:k + 1]
    return ""


home = read(HOME)
ed = read(EDITOR)
show = body_of(ed, "private void showTranscriptPanel(boolean show)")
station = body_of(ed, "public void onPreviewStationChanged()")
place = body_of(ed, "private void placeTranscriptPanel()")
place_home = body_of(home, "public void place(boolean previewPoppedOut)")

checks = [
    ("the drawer has a home class", bool(home)),
    ("popped out: into the root frame, full height, on the right",
     "root.addView(panel" in place_home and "MATCH_PARENT" in place_home and "Gravity.END" in place_home),
    ("inline: back at its own index with its own params", "home.addView(panel, Math.min(homeIndex" in place_home
     and "homeLp" in place_home),
    ("the width the user dragged is kept", "homeLp.width = width" in place_home),
    ("the place follows drawer open AND preview popped out",
     "transcriptPanelOpen && previewPip != null && previewPip.isPromoted()" in place),
    ("opening the drawer places it", show.count("placeTranscriptPanel()") >= 2),
    ("a pop-out or return places it", "placeTranscriptPanel()" in station),
]
fail = 0
for name, ok in checks:
    print(("PASS  " if ok else "FAIL  ") + name)
    fail += 0 if ok else 1
print("transcript home: %d passed, %d failed" % (len(checks) - fail, fail))
sys.exit(1 if fail else 0)
