"""The faults that were found by the first access walks and fixed: do they stay fixed?

  python access_fixed.py <folder of a run> [<folder> ...]      PASS or FAIL per fault, for the screens the folders hold.

A screen no folder holds is SKIP, never PASS.
"""
import glob
import os
import sys

import access_faults as af


def views(folders, name):
    for f in folders:
        for p in sorted(glob.glob(f + "/access/*_%s.xml" % name)):
            return [v for r in af.read(p) for v in r.all() if v.visible()]
    return None


def words(vs, *want):
    """The views showing exactly these words, and the ones cut off."""
    got = [v for v in vs if v.text in want]
    return got, [v for v in got if v.cut]


def whole(*want):
    def look(vs):
        got, cut = words(vs, *want)
        return bool(got) and not cut, "%d found, cut: %s" % (len(got), [v.text for v in cut])
    return look


def tool_names(vs):
    got = [v for v in vs if v.id.startswith("tool_") and v.id.endswith(("_label", "_icon"))]
    cut = [v.text for v in got if v.cut]
    return len(got) > 10 and not cut, "%d names and pictures, cut: %s" % (len(got), cut)


def counts(vs):
    got = [v for v in vs if v.id in ("undo_count", "redo_count")]
    return len(got) == 2 and not any(v.cut for v in got), str([(v.id, v.cut) for v in got])


def one_on(*want):
    def look(vs):
        row = [v for v in vs if v.press and v.text in want]
        on = [v.text for v in row if v.on]
        return len(row) == len(want) and len(on) == 1, "on: %s of %d" % (on, len(row))
    return look


def taps(*starts):
    def look(vs):
        got = [v for v in vs if v.told.startswith(starts)]
        return len(got) >= len(starts) and all(v.press for v in got), str([(v.told[:20], v.press) for v in got])
    return look


def no_icon_words(vs):
    bad = [v.said() for v in vs if v.press and not v.quiet and any("_" in w and af.icon(w) for w in v.said().split(", "))]
    return not bad, str(bad[:4])


def dock(vs):
    bad = [v.b for v in vs if v.press and not v.quiet and not v.said() and v.w > 1000 and v.b[1] > 1000 and v.cls == "LinearLayout"]
    return not bad, str(bad)


def time_pill(vs):
    got = [v for v in vs if v.id == "capture_time_pill"]
    return bool(got) and not any(v.cut for v in got), str([(v.text, v.cut, v.b) for v in got])


def paused_sign(vs):
    got = [v.text for v in vs if v.id == "capture_time_pill"]
    return bool(got) and "\u25cf" not in got[0], str(got)


CHECKS = [
    ("Studio: every tool's name and picture is whole", "editor", tool_names),
    ("Studio: the numbers under undo and redo are whole", "editor", counts),
    ("Studio: the picking bar's words are whole", "picking", whole("After", "Together", "More", "Delete", "Done")),
    ("Studio: the filter names are whole", "tool_filter", whole("Exposure", "Contrast", "Saturation")),
    ("Avatar: the open stage is told", "avatar", one_on("Set up", "Arrange", "Motion", "Perform")),
    ("Avatar: a screen reader can hold Talk and Blink", "avatar", taps("Hold to talk", "Blink (hold")),
    ("Avatar: the first cards' names are whole", "avatar", whole("Draw it in JoyBrush", "Bring pictures or a PSD", "Play with Topps")),
    ("Capture: the running time is whole", "camera_recording", time_pill),
    ("Capture: a paused film shows a pause sign, not the recording dot", "camera_paused", paused_sign),
    ("Lobby: Detect and Remote are whole", "lobby", whole("Detect", "Remote")),
    ("Library: no nameless button behind the chips", "library", dock),
    ("Story Board: no icon's word is read out", "storyboard", no_icon_words),
    ("Joybot's chat: no icon's word is read out", "joybot_chat", no_icon_words),
]


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    folders, bad = [f.rstrip("/\\") for f in sys.argv[1:]], 0
    for what, screen, check in CHECKS:
        vs = views(folders, screen)
        if vs is None:
            print("SKIP %s (no picture of %s)" % (what, screen))
            continue
        ok, why = check(vs)
        bad += not ok
        print("%s %s  %s" % ("PASS" if ok else "FAIL", what, "" if ok else why[:260]))
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
