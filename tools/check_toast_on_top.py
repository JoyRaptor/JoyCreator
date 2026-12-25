#!/usr/bin/env python3
"""A message is seen over whatever is open (12-25: "Copied" was drawn behind the sheet it was copied from).

JoyToast puts its banner above every open sheet and dialog by itself (ui/dialogkit/BannerWindow). This fails when new
code goes round that:
  1. a message that is not a JoyToast: Android's own Toast, a Snackbar (drawn in the screen, so behind a sheet), or
     JoyBanner.show called by anyone but JoyToast and the JoyBrush bridge;
  2. a sheet or dialog that JoyToast never hears of: before Android 10 it then cannot know the sheet is there. A
     DialogFragment and a StudioDialog are told of by themselves; one made by hand needs HoverLabels.watch(dialog) or
     SheetKit.install(dialog, ...), which it needs for its hover labels anyway;
  3. the banner no longer asking whether something is open.

What was there on 12-25 is in tools/toast_on_top_baseline.json: a few groups, each with why it may stay and its files
with their counts. More than that fails; fewer passes, with a reminder. A group without a reason fails.

    python -B tools/check_toast_on_top.py            # exit 0 = all clear
"""
import json
import os
import re
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
BASE = os.path.join(ROOT, "tools", "toast_on_top_baseline.json")
SOURCES = ("app/src/main/java", "studiokit/src/main/java", "joybrush-android/src/main/kotlin")
KIT = "app/src/main/java/com/fadcam/ui/dialogkit/"

COMMENT = re.compile(r'("(?:\\.|[^"\\\n])*")|/\*.*?\*/|//[^\n]*', re.S)
MESSAGE = re.compile(r"(?<![A-Za-z])Toast\s*\.\s*makeText\s*\(|\bnew\s+(?:android\.widget\.)?Toast\s*\(|\bSnackbar\s*\.\s*make\s*\(")
BANNER = re.compile(r"\bJoyBanner\s*\.\s*show\s*\(")
BANNER_MAY = {KIT + "JoyToast.java", KIT + "JoyBrushPopups.java", KIT + "JoyBanner.java"}
WINDOW = re.compile(r"\bnew\s+(?:[a-z]\w*\.)*(?:Dialog|BottomSheetDialog|SideSheetDialog|AppCompatDialog"
                    r"|AlertDialog\s*\.\s*Builder|MaterialAlertDialogBuilder)\s*\(")
KOTLIN_WINDOW = re.compile(r"(?<![\w])(?:Dialog|AlertDialog\.Builder)\(\w")
TOLD = re.compile(r"HoverLabels\s*\.\s*watch\s*\(|SheetKit\s*\.\s*install\s*\(|extends\s+\w*DialogFragment\b")


def code_of(text):
    """The source without its comments (words in quotes stay: they may hold //)."""
    return COMMENT.sub(lambda m: m.group(1) or " ", text)


def faults(rel, text):
    """(messages that are not a JoyToast, sheets JoyToast never hears of) in one file."""
    code = code_of(text)
    messages = len(MESSAGE.findall(code))
    if rel not in BANNER_MAY:
        messages += len(BANNER.findall(code))
    if rel == KIT + "JoyToast.java":
        messages = 0                    # the one stock toast there is: what it says when the app has no screen
    made = len((KOTLIN_WINDOW if rel.endswith(".kt") else WINDOW).findall(code))
    return messages, 0 if TOLD.search(code) else made


def read(rel):
    with open(os.path.join(ROOT, rel), encoding="utf-8", errors="replace") as fh:
        return fh.read()


def scan():
    found = {"messages": {}, "sheets": {}}
    for top in SOURCES:
        for dp, _, files in os.walk(os.path.join(ROOT, top)):
            for f in files:
                if not f.endswith((".java", ".kt")):
                    continue
                rel = os.path.relpath(os.path.join(dp, f), ROOT).replace(os.sep, "/")
                m, s = faults(rel, read(rel))
                if m:
                    found["messages"][rel] = m
                if s:
                    found["sheets"][rel] = s
    return found


def self_test():
    """The check itself: it must see each way round, and only those."""
    a = "app/src/main/java/x/A.java"
    want = [
        ('Toast.makeText(c, "a", 0).show();', (1, 0)),
        ('android.widget.Toast.makeText(c, "a", 0).show();', (1, 0)),
        ('JoyToast.makeText(c, "a", 0).show(); JoyToast.done(c, 1, 0).show();', (0, 0)),
        ('// Toast.makeText(c)\n/* new Dialog(c) */ String s = "http://x"; Toast.makeText(c, s, 0);', (1, 0)),
        ('Snackbar.make(root, "a", 1).show();', (1, 0)),
        ('JoyBanner.show(a, w, k, 1, null, null);', (1, 0)),
        ('Dialog d = new Dialog(c);', (0, 1)),
        ('new com.google.android.material.bottomsheet.BottomSheetDialog(c);', (0, 1)),
        ('Dialog d = new Dialog(c); HoverLabels.watch(d);', (0, 0)),
        ('BottomSheetDialog d = new BottomSheetDialog(c); SheetKit.install(d, null);', (0, 0)),
        ('class S extends BottomSheetDialogFragment { Dialog onCreateDialog() { return new BottomSheetDialog(c); } }', (0, 0)),
        ('new PerformDialog(a).open(); StudioDialog.builder(c);', (0, 0)),
    ]
    return ["%r: %s, not %s" % (src, faults(a, src), w) for src, w in want if faults(a, src) != w]


def main():
    bad = ["the check itself is wrong: " + w for w in self_test()]
    with open(BASE, encoding="utf-8") as fh:
        groups = json.load(fh)
    allowed = {"messages": {}, "sheets": {}}
    for g in groups:
        if not g.get("why", "").strip():
            bad.append("a group in tools/toast_on_top_baseline.json does not say why: %s" % ", ".join(g["files"]))
        allowed[g["kind"]].update(g["files"])
    found = scan()
    say = {"messages": "a message that may be drawn behind an open sheet: use JoyToast",
           "sheets": "a sheet or dialog JoyToast never hears of: use StudioDialog, or call HoverLabels.watch(dialog)"}
    for kind, files in found.items():
        for rel, n in sorted(files.items()):
            may = allowed[kind].get(rel, 0)
            if n > may:
                bad.append("%s: %d (allowed %d): %s" % (rel, n, may, say[kind]))
        for rel, may in sorted(allowed[kind].items()):
            if may > files.get(rel, 0):
                print("note: %s has only %d left: lower its count in the baseline" % (rel, files.get(rel, 0)))
    banner, hover = code_of(read(KIT + "JoyBanner.java")), code_of(read("app/src/main/java/com/fadcam/ui/faditor/util/HoverLabels.java"))
    asks, adds = banner.find("BannerWindow.covered(a)"), banner.find("layer.onScreen.run()")
    if asks < 0 or adds < 0 or asks > adds:
        bad.append("JoyBanner draws in the screen without asking whether a sheet lies over it (BannerWindow.covered)")
    if hover.count("JoyBanner.opening(") < 3:
        bad.append("HoverLabels no longer tells JoyBanner of every sheet, dialog and pop-up that opens (JoyBanner.opening)")
    if bad:
        print("FAIL: a message would not be seen over an open sheet:")
        for b in bad:
            print("  " + b)
        return 1
    print("ok: messages go above open sheets (%d old plain ones, %d sheets not told of, each with its reason)"
          % (sum(found["messages"].values()), sum(found["sheets"].values())))
    return 0


if __name__ == "__main__":
    sys.exit(main())
