#!/usr/bin/env python3
"""Fail if a string the app can show says FadCam / FadRec / FadMic / Faditor.

Allowed: the strings in ALLOW, each with its reason, and search keywords
(settingshub_*_names), which are never shown. Strings no code reads are dead
weight and also count, so a dead "FadCam" sentence cannot come back.
"""
import glob, re, sys
ALLOW = {
    "aboutjoy_based_on",   # credit to the project Joy Creator is built on
    "debug_log_older",     # names a folder that is really called FadCam: old debug logs may still lie there in Downloads
}
ALLOW_PREFIX = ("settingshub_",)
pat = re.compile(r'<string name="([^"]+)"[^>]*>([^<]*)</string>')
bad = []
for f in sorted(glob.glob("app/src/main/res/values*/*.xml")):
    for m in pat.finditer(open(f, encoding="utf-8").read()):
        n, t = m.groups()
        if n in ALLOW or n.startswith(ALLOW_PREFIX):
            continue
        if re.search(r"fad(cam|rec|mic|itor)", t, re.I):
            bad.append(f"{f}: {n}")
for b in bad:
    print("FAIL:", b)
print("visible FadCam text:", len(bad), "problem(s)")
sys.exit(1 if bad else 0)
