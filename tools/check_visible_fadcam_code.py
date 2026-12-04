#!/usr/bin/env python3
"""Fail if a sentence written in code (not in strings.xml) shows the old FadCam names to the user.

Looks at Java string literals that have a space and one of the old brand words. The slide runtime's
JavaScript object really is called Faditor (Faditor.register / Faditor.seek / "the Faditor object"),
log lines are never shown, and the files in ALLOW name FadCam on purpose.
Also checks that the Menu switch lets go when the overlay permission is taken away while the app is open.
"""
import pathlib, re, sys
ALLOW = {"AboutFragment.java", "HelpBook.java",   # credit to the project Joy Creator is built on
         "FadCamFolderMove.java",                  # names the old folders it moves
         "EffectStack.java"}                       # internal error, never shown
LITERAL = re.compile(r'"(?:[^"\\\n]|\\.)*"')
BRAND = re.compile(r'\bFad(?:Cam|Rec|Mic|Shot|itor)\b(?!\.\w| object)')
bad = []
for p in sorted(pathlib.Path("app/src/main/java").rglob("*.java")):
    if p.name in ALLOW:
        continue
    for n, line in enumerate(p.read_text(encoding="utf-8").splitlines(), 1):
        code = line.strip()
        if code.startswith(("//", "*", "/*", "import ")) or re.search(r"\b(?:FLog|Log)\.", code):
            continue
        for s in LITERAL.findall(line):
            if " " in s and BRAND.search(s):
                bad.append(f"{p.as_posix()}:{n}: {s[:90]}")
home = pathlib.Path("app/src/main/java/com/fadcam/fadrec/ui/FadRecHomeFragment.java").read_text(encoding="utf-8")
resume = re.search(r"public void onResume\(\) \{.*?\n    \}", home, re.S)
if not resume or "dropFloatingControlsIfRevoked();" not in resume.group(0):
    bad.append("FadRecHomeFragment.onResume does not turn the Menu switch off when the overlay permission is gone")
for b in bad:
    print("FAIL:", b)
print("old names written in code:", len(bad), "problem(s)")
sys.exit(1 if bad else 0)
