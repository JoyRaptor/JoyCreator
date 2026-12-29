#!/usr/bin/env python3
"""The website check: a made-up website in a scratch copy fails it, in each place it can stand; what nobody asks does not.
Run: python -B tools/test_check_hosts.py"""
import contextlib, io, os, shutil, sys, tempfile
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import check_hosts as c

bad = []
def check(name, ok):
    if not ok: bad.append(name)
    print(("ok   " if ok else "FAIL ") + name)

ROOT = os.path.dirname(HERE)
WIKI = "app/src/main/java/cc/joycreator/wiki/WikiApi.java"

def run(path=None, words=None, change=None):
    """Exit code and words of the check on a scratch copy with the real list, the real page and one real file."""
    with tempfile.TemporaryDirectory() as d:
        for f in (c.LIST, c.PAGE, WIKI):
            os.makedirs(os.path.dirname(os.path.join(d, f)), exist_ok=True)
            shutil.copy(os.path.join(ROOT, f), os.path.join(d, f))
        if path:
            os.makedirs(os.path.dirname(os.path.join(d, path)), exist_ok=True)
            with open(os.path.join(d, path), "w", encoding="utf-8") as f: f.write(words)
        if change:
            f, old, new = change
            with open(os.path.join(d, f), encoding="utf-8") as h: s = h.read()
            assert old in s, old
            with open(os.path.join(d, f), "w", encoding="utf-8") as h: h.write(s.replace(old, new, 1))
        out = io.StringIO()
        with contextlib.redirect_stdout(out): code = c.main(["--root", d])
        return code, out.getvalue()

J = "app/src/main/java/a/A.java"
def red(name, path, words, host="made-up-website.com"):
    code, out = run(path, words)
    check(name, code == 1 and "NEW HOST " + host in out)
def green(name, path, words):
    check(name, run(path, words)[0] == 0)

check("the scratch copy as it is passes", run()[0] == 0)
red("a whole address in Java fails", J, 'class A { String u = "https://made-up-website.com/v1?q="; }')
red("a bare name in a list fails", J, 'class A { String[] h = {"made-up-website.com"}; }')
red("one more name in the Wikipedia card's own list fails", *(lambda s: (WIKI, s.replace('HOSTS = {', 'HOSTS = {"*.made-up-website.com", ')))(open(os.path.join(ROOT, WIKI), encoding="utf-8").read()), host="*.made-up-website.com")
red("a name joined to https:// fails", J, 'class A { String u = "https://" + "made-up-website.com/a"; }')
red("a Kotlin file of JoyBrush fails", "joybrush-android/src/main/kotlin/A.kt", 'val u = "wss://made-up-website.com"')
red("a build setting fails", "app/build.gradle.kts", 'buildConfigField("String", "BASE", "\\"https://made-up-website.com/\\"")')
red("a web page of the app fails", "app/src/main/assets/a.html", "<script src=https://made-up-website.com/a.js></script>")
red("a script of the app fails", "app/src/main/assets/a.js", "fetch(`https://made-up-website.com/${x}`)")
red("a resource fails", "app/src/main/res/values/a.xml", '<resources><string name="u">https://made-up-website.com</string></resources>')
red("a number for a name fails", J, 'class A { String u = "http://8.8.4.4/x"; }', "8.8.4.4")
code, out = run(J, 'class A { String u = "https://user:not-a-real-pass@made-up-website.com/v1?key=not-a-real-key"; }')
check("neither a key nor a password in an address is printed", code == 1 and "not-a-real" not in out)
green("a comment passes", J, "// see https://made-up-website.com\n/* https://made-up-website.com */ class A { }")
green("the phone itself, the home network and example.com pass", J, 'class A { String[] u = {"http://127.0.0.1:80", "http://192.168.1.20:4096", "http://studio-pc.local", "https://example.com/a"}; }')
green("the name of a package passes", J, 'class A { String p = "com.fadcam.app", q = "cc.joycreator.app"; }')
green("a layout's own first line passes", "app/src/main/res/layout/a.xml", '<View xmlns:android="http://schemas.android.com/apk/res/android" xmlns:x="http://made-up-website.com"/>')
green("code only for tests passes", "app/src/androidTest/java/A.java", 'class A { String u = "https://made-up-website.com"; }')
code, out = run(change=(c.PAGE, "**Wikipedia card**", "**Another card**"))
check("a list line whose row is gone from the page fails", code == 1 and 'points at "Wikipedia card"' in out)
sys.exit(1 if bad else 0)
