#!/usr/bin/env python3
"""FR1-e: the FadCam leftovers the owner agreed to remove (ROADMAP S10, "Yes, in one pass") stay removed.

Fails when any listed class file or drawable comes back, or when anything under app/src (code, layouts, manifest,
proguard, resources) names one of them again. Run from the repo root: python -B tools/check_dead_fadcam.py
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "src")

CLASSES = [
    "VideoPlayerSettingsBottomSheetFragment",
    "ViewPagerAdapter",
    "AdvancedSettingsFragment",
    "BehaviorSettingsFragment",
    "MiniAppInfoBottomSheetFragment",
    "RecordsOptionsBottomSheet",
    "AppIconGridBottomSheet",
    "ShortcutIconGridBottomSheet",
    "AppIconAdapter",
    "IconRainView",
    "StreamOrientationBottomSheet",
]
DRAWABLES = ["forensics_board_doodles", "forensics_doodle_pattern", "forensics_empty_icon_bg"]
TEXT_EXT = (".java", ".kt", ".xml", ".pro", ".cfg", ".txt", ".json", ".gradle", ".kts")


def main(root=SRC):
    problems = []
    names = CLASSES + DRAWABLES
    pat = re.compile(r"\b(" + "|".join(re.escape(n) for n in names) + r")\b")
    for base, _dirs, files in os.walk(root):
        for f in files:
            stem = os.path.splitext(f)[0]
            path = os.path.join(base, f)
            rel = os.path.relpath(path, root).replace(os.sep, "/")
            if stem in names:
                problems.append("%s: file is back" % rel)
                continue
            if not f.endswith(TEXT_EXT):
                continue
            try:
                with open(path, encoding="utf-8", errors="replace") as fh:
                    for n, line in enumerate(fh, 1):
                        m = pat.search(line)
                        if m and not line.lstrip().startswith(("//", "*", "/*", "<!--")):
                            problems.append("%s:%d names %s" % (rel, n, m.group(1)))
            except OSError:
                pass
    return problems


if __name__ == "__main__":
    probs = main(sys.argv[1] if len(sys.argv) > 1 else SRC)
    for p in probs:
        print("FAIL " + p)
    print("dead FadCam leftovers: %s" % ("%d problem(s)" % len(probs) if probs else "none, all gone"))
    sys.exit(1 if probs else 0)
