"""STU-4 / F3 (Note 9 12-05 and 12-06, Fold and tablet 11-15): an added sound was not drawn.

The timeline draws a sound clip from its sound ROWS (setLayerTracks, fed by syncTimelineOverlays), not from the
plain sound list (setAudioClips). The add paths updated only the list, so the length grew and Play made sound,
but the clip stayed undrawn and untappable until something else rebuilt the rows: adding a picture, toggling a
lane, or reopening. In a sound-only project nothing else did.

Rule checked: in FaditorEditorActivity, every method that adds a sound to the project's timeline rebuilds the
rows afterwards, on the same path (before any early return): it calls showAddedAudio(...) or
syncTimelineOverlays().
"""
import re
import sys

PATH = "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java"
ADD = re.compile(r"project\.getTimeline\(\)\.addAudioClip\(")
REBUILD = re.compile(r"showAddedAudio\(|syncTimelineOverlays\(\)")
METHOD = re.compile(r"^    (private|public|protected)[^;=]*\(")


def main() -> int:
    lines = open(PATH, encoding="utf-8").read().split("\n")
    starts = [i for i, l in enumerate(lines) if METHOD.match(l)]
    bad, seen = [], 0
    for n, line in enumerate(lines):
        if not ADD.search(line):
            continue
        seen += 1
        start = max(i for i in starts if i <= n)
        # The path after the add: up to the method's end or the first plain "return;" after it.
        rest = []
        for j in range(n + 1, len(lines)):
            if lines[j] == "    }":
                break
            rest.append(lines[j])
            if lines[j].strip() == "return;":
                break
        if not REBUILD.search("\n".join(rest)):
            bad.append(f"{PATH}:{n + 1} ({lines[start].strip()[:70]})")
    if seen == 0:
        print("FAIL: no sound-adding path found (did the code move?)")
        return 1
    for b in bad:
        print("FAIL: a sound is added but its timeline row is never rebuilt: " + b)
    if bad:
        return 1
    print(f"ok   all {seen} sound-adding paths rebuild the timeline rows (the clip is drawn at once)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
