#!/usr/bin/env python3
"""A time of day on screen follows the phone's own 12 or 24 hour clock (ACC-1).

A fixed pattern such as "h:mm a" shows 3:12 PM to somebody whose phone says 15:12. Use com.fadcam.ui.ClockWords,
android.text.format.DateUtils or java.text.DateFormat instead. Fixed patterns that are right (a log, a stamp in a file,
the date burnt into a film, the clock widget with its own setting) are named below with how many there are.
Run: python -B tools/check_clock_times.py
"""
import glob
import os
import re
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
RIGHT = {
    "CrashReport.java": 1, "Log.java": 1, "ReplyReport.java": 1, "ExportManager.java": 1,          # logs and reports
    "DetailsFacts.java": 1, "DetailsReader.java": 1,                                               # what a file says of itself
    "ScreenStamp.java": 1, "DigitalForensicsEventRecorder.java": 1, "RecordingService.java": 1,    # burnt into the film
    "WatermarkSettingsFragment.java": 2,                                                           # how that will look
    "ShortcutsSettingsFragment.java": 2, "ClockWidgetProvider.java": 2,                            # the widget's own setting
    "PhotoStorageHelper.java": 1, "WatermarkManager.java": 1, "LegacyFolderMove.java": 2,        # burnt in; a file's own stamp
    "ProjectSelectionDialogActivity.java": 1, "ForensicsInsightsFragment.java": 2,                 # owed: old FadCam screens
}
PATTERN = re.compile(r'SimpleDateFormat\(\s*"([^"]*[hH]:mm[^"]*)"')


def main():
    bad = []
    for top, ext in (("app/src/main/java", "java"), ("app/src/main/java", "kt"), ("joybrush-android/src/main", "kt"),
                     ("studiokit/src/main", "java")):
        for f in glob.glob(os.path.join(ROOT, top, "**", "*." + ext), recursive=True):
            found = PATTERN.findall(open(f, encoding="utf-8", errors="replace").read())
            if len(found) > RIGHT.get(os.path.basename(f), 0):
                bad.append("%s: %s" % (os.path.relpath(f, ROOT), ", ".join('"%s"' % x for x in found)))
    for b in bad:
        print("a fixed clock pattern: " + b)
    print("clock times: %d new fixed patterns" % len(bad) if bad else "ok: times follow the phone's clock")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
