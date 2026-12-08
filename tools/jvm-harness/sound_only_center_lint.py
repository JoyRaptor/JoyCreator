"""STU-4 (Note 9, 12-07): in a sound-only project the ruler's 0 s sat at the left edge while the playhead line in the
middle read 00:00.000, so the ruler under the playhead said about 5 s. It lined up only after a scrub.

Cause, in EditorTimelineView: the content is scrolled so the playhead's moment sits under the centre line by
centerPlayhead(). With no spine clip that never ran: onSizeChanged centred only "if (!segments.isEmpty())", and
setAudioClips (how a sound-only project gets its only content) laid the sounds out without centring.

Rules checked:
  - onSizeChanged centres whenever there is anything on the time axis (spine clips OR sounds);
  - setAudioClips centres the playhead when there is no spine (a project with a spine keeps its scroll as before).
"""
import re
import sys

PATH = "app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java"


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
    src = open(PATH, encoding="utf-8").read()
    bad = []
    size = body_of(src, "protected void onSizeChanged(int w, int h, int oldw, int oldh)")
    if not size:
        bad.append("onSizeChanged not found (did the code move?)")
    elif "centerPlayhead()" not in size or not re.search(r"audioClips\.isEmpty\(\)", size):
        bad.append("onSizeChanged centres the playhead only when there are spine clips, not for a sound-only project")
    aud = body_of(src, "public void setAudioClips(@NonNull List<AudioClip> clips)")
    if not aud:
        bad.append("setAudioClips not found (did the code move?)")
    elif not re.search(r"segments\.isEmpty\(\)[^;]*\)\s*centerPlayhead\(\)", aud):
        bad.append("setAudioClips does not centre the playhead when there is no spine (sound-only project)")
    for b in bad:
        print("FAIL: " + b)
    if bad:
        return 1
    print("ok   a sound-only project's ruler lines up with the playhead from the start")
    return 0


if __name__ == "__main__":
    sys.exit(main())
