#!/usr/bin/env python3
"""The hover label check for views built in code: a button without words fails it, also one that only answers a press.
Run: python -B tools/test_check_hover_code.py"""
import os, subprocess, sys, tempfile
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SIGNS = "app/src/main/java/com/fadcam/ui/capture/CaptureSigns.java"
PAGE = "app/src/main/java/a/A.java"
LABEL = "SheetKit.label(v, label);"

bad = []
def check(name, ok):
    if not ok: bad.append(name)
    print(("ok   " if ok else "FAIL ") + name)

def run(line, signs=lambda s: s):
    """Exit code and words of the check where one file builds a button, with the real CaptureSigns beside it."""
    with tempfile.TemporaryDirectory() as d:
        for f in (SIGNS, PAGE): os.makedirs(os.path.dirname(os.path.join(d, f)), exist_ok=True)
        with open(os.path.join(ROOT, SIGNS), encoding="utf-8") as h: s = h.read()
        with open(os.path.join(d, SIGNS), "w", encoding="utf-8") as h: h.write(signs(s))
        with open(os.path.join(d, PAGE), "w", encoding="utf-8") as h:
            h.write("class A { void a() {\n TextView b = new TextView(c);\n " + line + "\n b.setOnClickListener(x -> go());\n} }\n")
        r = subprocess.run([sys.executable, "-B", os.path.join(HERE, "check_hover_code.py")], cwd=d, capture_output=True, text=True)
        return r.returncode, r.stdout

def red(name, line, **more):
    code, out = run(line, **more)
    check(name, code == 1 and "NO HOVER LABEL " + PAGE + " b TextView" in out)
def green(name, line): check(name, run(line)[0] == 0)

def without(s):
    assert s.count(LABEL) == 1, "CaptureSigns.press is written another way now: look at this test and at the check"
    return s.replace(LABEL, "")

red("a button without words fails", "")
red("a button that only answers a press fails", "SheetKit.press(b);")
red("words on another view do not help it", "CaptureSigns.press(other, getString(R.string.hint));")
red("empty words are none", 'CaptureSigns.press(b, "");')
red("no words at all are none", "CaptureSigns.press(b, null);")
red("CaptureSigns.press counts only while it gives the label", "CaptureSigns.press(b, getString(R.string.hint));", signs=without)
green("words through CaptureSigns.press pass", "CaptureSigns.press(b, getString(R.string.hint));")
green("words through SheetKit.label pass", "SheetKit.label(b, getString(R.string.hint));")

print("hover-code check, its own test:", "FAIL " + str(len(bad)) if bad else "ok")
sys.exit(1 if bad else 0)
