#!/usr/bin/env python3
"""The translation check: words not translated yet fall back and pass; a real fault in a translation still fails.
Run: python -B tools/test_check_strings.py"""
import os, sys
import xml.etree.ElementTree as ET
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_strings as c

bad = []
def check(name, ok):
    if not ok: bad.append(name)
    print(("ok   " if ok else "FAIL ") + name)

def faults(lang, en, tr, dups=()):
    d = lambda body: {e.get("name"): e for e in ET.fromstring("<resources>" + body + "</resources>")}
    hard, _, missing = c.check_lang(lang, d(en), d(tr), list(dups), False, False)
    return [h[0] for h in hard], missing

S = '<string name="a">%s</string>'
P = '<plurals name="p">%s</plurals>'
ONE, OTHER = '<item quantity="one">%1$d thing</item>', '<item quantity="other">%1$d things</item>'

check("a word not translated yet passes, and is counted", faults("de", S % "Hello", "") == ([], ["a"]))
h, m = faults("ru", P % (ONE + OTHER), P % OTHER)
check("a plural form not written yet passes, and is counted", h == [] and m == ["p (few,many,one)"])
check("a plural with no 'other' fails (Android would close the app)", faults("de", P % (ONE + OTHER), P % ONE)[0].count("PLURAL") == 1)
check("a lost number fails", faults("de", S % "%1$d left", S % "Rest")[0] == ["PLACEHOLDER"])
check("a lost number in a plural fails", "PLACEHOLDER" in faults("de", P % (ONE + OTHER), P % (ONE + '<item quantity="other">Dinge</item>'))[0])
check("an old FadCam name fails", faults("de", S % "Joy Creator", S % "FadCam")[0] == ["BRAND"])
check("a bare apostrophe fails", faults("fr", S % "The app", S % "L'app")[0] == ["ESCAPE"])
check("words English no longer has fail", faults("de", "", S % "Hallo")[0] == ["EXTRA"])
check("words defined twice fail", faults("de", S % "Hi", S % "Hallo", ["a"])[0] == ["DUPLICATE"])
sys.exit(1 if bad else 0)
