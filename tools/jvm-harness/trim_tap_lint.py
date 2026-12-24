"""STU-4 F1 (Note 9 11-15 and 12-05, tablet 11-15): a TAP on a trim handle at a cut broke the clock and the preview.

Split a clip so the playhead sits on the cut, tap (no drag) the left piece's right handle: the clock read double
(00:05 for a cut at 2.584) and the preview dropped to the clip's first frame, while the pink pill kept the right time.

Cause, in FaditorEditorActivity's onTrimFinished:
  1. A tap fires onTrimFinished with nothing changed (no onTrimChanged ever ran, so preTrimInMs is still -1), and it
     still rebuilt the player (updateTrimBounds seeks to the clip's first frame) and re-wrote the in/out points.
  2. The clock was measured from the SELECTED clip's start (the left piece, 0) but shown against the clip UNDER the
     playhead (the right piece, which starts at the cut), so the cut's time was counted twice.

Rules checked in onTrimFinished:
  - before anything is written or the player is touched, a tap (preTrimInMs < 0) returns;
  - the clock is measured from the clip under the playhead (clipUnderPlayhead), never from selectedClipIndex.
"""
import re
import sys

PATH = "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java"


def main() -> int:
    src = open(PATH, encoding="utf-8").read()
    m = re.search(r"public void onTrimFinished\(int segmentIndex, float startFraction, float endFraction\) \{(.*?)\n            \}\n",
                  src, re.S)
    if not m:
        print("FAIL: onTrimFinished not found (did the code move?)")
        return 1
    body = m.group(1)
    # its second half is a method of its own, shared with a screen reader's trim: read as if written out here
    shared = re.search(r"private void finishFilmTrim\(int segmentIndex,.*?\) \{(.*?)\n    \}\n", src, re.S)
    call = "finishFilmTrim(segmentIndex, clip, fPreIn, fPreOut, newIn, newOut);"
    if shared and call in body:
        body = body.replace(call, shared.group(1))
    bad = []
    tap = re.search(r"if \(preTrimInMs < 0\)[^;{]*\{[^}]*return;", body)
    first_write = min([i for i in (body.find("setInPointMs"), body.find("updateTrimBounds"),
                                   body.find("recordTrimMaybeMirrored")) if i >= 0] or [len(body)])
    if not tap or tap.start() > first_write:
        bad.append("a tap on a trim handle (preTrimInMs < 0) does not return before the trim is written and the player rebuilt")
    clock = body[body.find("updateTrimBounds"):] if "updateTrimBounds" in body else body
    if "selectedClipIndex" in clock:
        bad.append("the clock after a trim is measured from selectedClipIndex, not the clip under the playhead")
    if "clipUnderPlayhead()" not in clock:
        bad.append("the clock after a trim does not use clipUnderPlayhead() (the clip the clock is shown against)")
    for b in bad:
        print("FAIL: " + b)
    if bad:
        return 1
    print("ok   a tap on a trim handle changes nothing, and the clock after a trim counts the cut once")
    return 0


if __name__ == "__main__":
    sys.exit(main())
