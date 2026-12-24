#!/usr/bin/env python3
"""SHELL-31: every recorder watches for a full disk.

A file under app/src/main/java that builds a video recording pipeline must refuse to start without
room, watch the free space while it runs, and stop (keeping the file) when a write fails.
Usage: python3 tools/check_recorders_watch_room.py     exit 1 = a recorder is unguarded
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "java"
BUILDS = re.compile(r"new\s+(?:com\.fadcam\.[\w.]*?\.)?(?:GLRecordingPipeline|ScreenRecordingPipeline\.Builder)\s*\(")
SAVES = re.compile(r"\bstartRecording\s*\(|\bstartMuxer|\bMediaMuxer\b")
NEEDS = {
    "refuses to start without room (RecordingRoom.enoughToStart)": "RecordingRoom.enoughToStart",
    "watches free space (RecordingRoomWatch or RecordingRoom.mustStop)": ("RecordingRoomWatch", "RecordingRoom.mustStop"),
    "stops when a write fails (setWriteFailureListener)": "setWriteFailureListener",
}


def main():
    found, bad = 0, 0
    for path in sorted(ROOT.rglob("*.java")):
        text = path.read_text(encoding="utf-8", errors="replace")
        if not BUILDS.search(text):
            continue
        # A live picture before a take saves nothing, so it cannot fill the phone (BothPreview).
        if "startPreviewOnlyRendering(" in text and not SAVES.search(text):
            continue
        found += 1
        for what, tokens in NEEDS.items():
            tokens = (tokens,) if isinstance(tokens, str) else tokens
            if not any(t in text for t in tokens):
                bad += 1
                print("FAIL %s never %s" % (path.relative_to(ROOT).as_posix(), what))
    if found < 3:
        print("FAIL expected the camera, screen and front-and-back recorders, found %d" % found)
        bad += 1
    print("recorders watch for room: %d recorder file(s), %d problem(s)" % (found, bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
