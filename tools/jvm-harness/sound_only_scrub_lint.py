"""STU-4 (Note 9, 12-07): scrubbing a sound-only project moved the ruler and the pink pill, but the clock stayed 00:00
and the sound did not seek; pressing play while it was playing and then scrubbing left the audio clock fighting the
finger.

Cause: EditorTimelineView.updatePlayheadFromX told the editor about a scrub only through onPlayheadSeeked(segment,
fraction), which needs a spine clip ("listener != null && !segments.isEmpty()"). A project with only sounds has no
segment, so the editor never heard of the scrub.

Rules checked:
  - the timeline reports a scrub in a sound-only project (no segments) through onSoundOnlyPlayheadScrubbed(ms);
  - the editor's handler stops sound-only playback (like any seek), moves the clock (timeCurrent) and the overlay
    time, and seeks the sound players to the new moment.
"""
import re
import sys

VIEW = "app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java"
EDITOR = "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java"


def body_of(src: str, signature: str) -> str:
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


def main() -> int:
    view = open(VIEW, encoding="utf-8").read()
    editor = open(EDITOR, encoding="utf-8").read()
    bad = []
    if not re.search(r"default void onSoundOnlyPlayheadScrubbed\(long timelineMs\)", view):
        bad.append("the timeline listener has no onSoundOnlyPlayheadScrubbed(long) for a scrub without a spine clip")
    # W1-P013: the one-argument form only forwards; the body lives in the (x, exactMs) form.
    upd = body_of(view, "private void updatePlayheadFromX(float x, long exactMs)")
    if not re.search(r"segments\.isEmpty\(\)[^;]*\)\s*\{?\s*listener\.onSoundOnlyPlayheadScrubbed\(", upd):
        bad.append("updatePlayheadFromX does not report a scrub when there are no segments (sound-only project)")
    h = body_of(editor, "public void onSoundOnlyPlayheadScrubbed(long timelineMs)")
    if not h:
        bad.append("the editor does not handle onSoundOnlyPlayheadScrubbed")
    else:
        # The clock and every layer move in one call (12-24); that call must do both, with the timeline's own time.
        tick = body_of(editor, "private void updateCurrentTimeDisplay(long positionInCurrentSegmentMs)")
        if "updateCurrentTimeDisplay(" in h:
            if "absoluteMs = overlayClockMs(" not in tick:
                bad.append("updateCurrentTimeDisplay does not take the timeline's own time where there is no film")
            h += tick
        for need, why in (("timeCurrent.setText", "move the clock"),
                          ("seekAudioPlayersTo(", "seek the sound"),
                          ("audioTailActive = false", "stop sound-only playback on a scrub"),
                          ("setTextOverlayPlayhead(", "move the overlay time")):
            if need not in h:
                bad.append("the sound-only scrub handler does not " + why + " (" + need + ")")
    for b in bad:
        print("FAIL: " + b)
    if bad:
        return 1
    print("ok   a scrub in a sound-only project moves the clock and seeks the sound")
    return 0


if __name__ == "__main__":
    sys.exit(main())
