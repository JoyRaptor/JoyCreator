#!/usr/bin/env python3
"""Every outside website the app's code names is on the written list, and the list points at the page that says what is sent.

  the list:  tasks/launch/store/outside-hosts.md          (host | row of the page, or "not asked: why")
  the page:  tasks/launch/store/what-the-app-sends.md

Fails on a host in the app's code that is not on the list, on a list line whose row is not on the page, and on a line that
cannot be read. A listed host the code no longer names is only told. It prints host names and places, never a whole
address: an address may hold a key.

What it reads: words in quotes in the app's own Java, Kotlin, C and C++ (comments left out), its own pages and scripts in
assets, its resources and manifests, and its Gradle files' BuildConfig words. Code only for tests is not read.
What it CANNOT see:
  - a host put together at run time ("api." + name), or one that comes from an answer, a saved project or a download
  - an address the person types (Joybot's own service, My online library, a card's website, the computer link)
  - hosts inside the libraries the app brings along, compiled files and packed web scripts (*.min.js are read, zips are not)
  - what is really sent; that is on the page, by hand
So green means "no new name in the code", not "nothing else is asked".

Usage: python -B tools/check_hosts.py             exit 0 = every host is on the list
       python -B tools/check_hosts.py --places    also every host with the files that name it
       python -B tools/check_hosts.py --root DIR  another copy of the repository (for its test)
"""
import os
import re
import sys

LIST, PAGE = "tasks/launch/store/outside-hosts.md", "tasks/launch/store/what-the-app-sends.md"
MODULES = ("app", "joybrush", "joybrush-android", "joyassets", "studiokit")
CODE, TEXT = (".java", ".kt", ".kts", ".c", ".cc", ".cpp", ".h", ".hpp"), (".xml", ".html", ".htm", ".js", ".mjs", ".css", ".json", ".svg", ".properties")
SKIP = re.compile(r"build|\.gradle|\.git|\.cxx|node_modules|test|.*Test|(?:androidT|t)est[A-Z].*")

# Longest first: a text block, a string, a character, then the two kinds of comment. What a comment says is not asked by anyone.
TOKEN = re.compile(r'"""(?P<block>.*?)"""|"(?P<text>(?:\\.|[^"\\\n])*)"|\'(?:\\.|[^\'\\\n])*\'|//[^\n]*|/\*.*?\*/', re.S)
NAME = r"(?:\*\.)?(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}"
WITH_SCHEME = re.compile(r"(?:https?|wss?|ftp|rtmps?):(?:\\?/){2}(?:[^/\s\"'<>@\\]*@)?(" + NAME + r")", re.I)
# A bare host ("*.wikipedia.org", "nominatim.openstreetmap.org/reverse"): the whole of the words in quotes, with a well-known ending
ENDS = "com org net io ai cc dev app co eu de uk fr nl ru cn jp us me tv info xyz cloud sh gg ly be to x"
BARE = re.compile(r"(?://)?(" + NAME + r")(?::\d+)?(?:/\S*)?", re.I)
# "com.fadcam.app", "org.json.net": the name of a package, not of a website
PACKAGE = re.compile(r"(?:com|org|net|io|cc|dev|de|androidx?|kotlinx?|javax?)\.", re.I)
OWN_NET = re.compile(r"(?:.*\.)?(?:local|localhost|test|invalid|example|lan|home|example\.(?:com|org|net))$", re.I)
NUMBERS = re.compile(r"(?:(?:https?|wss?|ftp|rtmps?):(?:\\?/){2}|^)((?:\d{1,3}\.){3}\d{1,3})(?![\d.])", re.I)
OWN_NUMBERS = re.compile(r"(?:0|10|127|255|224|239)\.|192\.168\.|169\.254\.|172\.(?:1[6-9]|2\d|3[01])\.|203\.0\.113\.|198\.51\.100\.|192\.0\.2\.")


def in_words(words):
    """The outside hosts in one piece of words."""
    found = {m.group(1).lower() for m in WITH_SCHEME.finditer(words)}
    m = BARE.fullmatch(words.strip())
    if m and not PACKAGE.match(m.group(1)) and m.group(1).rsplit(".", 1)[1].lower() in ENDS.split():
        found.add(m.group(1).lower())
    found |= {n for n in NUMBERS.findall(words) if not OWN_NUMBERS.match(n)}
    return {h for h in found if not OWN_NET.match(h)}


def quoted(code):
    """(words, where it starts) of everything in quotes, comments left out."""
    for m in TOKEN.finditer(code):
        w = m.group("block") if m.group("block") is not None else m.group("text")
        if w:
            yield w, m.start()


def files(root):
    for module in MODULES:
        for at, dirs, names in os.walk(os.path.join(root, module)):
            dirs[:] = sorted(d for d in dirs if not SKIP.fullmatch(d))
            for n in sorted(names):
                if n.lower().endswith(CODE + TEXT):
                    yield os.path.join(at, n)


def hosts(root):
    """host -> the places that name it, "path:line"."""
    out = {}
    for path in files(root):
        with open(path, encoding="utf-8", errors="replace") as f:
            words = f.read()
        if "." not in words:
            continue
        rel = os.path.relpath(path, root).replace(os.sep, "/")
        if path.lower().endswith(CODE):
            seen = [(h, at) for w, at in quoted(words) for h in in_words(w)]
        else:
            words = re.sub(r"<!--.*?-->", lambda m: "\n" * m.group(0).count("\n"), words, flags=re.S)
            words = re.sub(r"\bxmlns(?::\w+)?\s*=\s*(\"[^\"]*\"|'[^']*')", "", words)      # the name of a dialect, asked by nobody
            seen = [(m.group(1).lower(), m.start()) for m in WITH_SCHEME.finditer(words) if not OWN_NET.match(m.group(1))]
            if not path.lower().endswith(".xml"):
                seen += [(h, at) for w, at in quoted(words) for h in in_words(w)]
        for h, at in seen:
            place = "%s:%d" % (rel, words.count("\n", 0, at) + 1)
            if place not in out.setdefault(h, []):
                out[h].append(place)
    return out


def listed(root):
    """(host -> its "where" words, what is wrong with the list)."""
    with open(os.path.join(root, PAGE), encoding="utf-8") as f:
        titles = set(re.findall(r"\*\*(.+?):?\*\*", f.read()))
    good, wrong = {}, []
    with open(os.path.join(root, LIST), encoding="utf-8") as f:
        for n, line in enumerate(f, 1):
            cells = [c.strip() for c in line.strip().strip("|").split("|")]
            if not line.startswith("| `"):
                continue
            host = cells[0].strip("`").lower()
            if len(cells) != 2 or not cells[1]:
                wrong.append("%s:%d: a line is | `host` | row of the page |" % (LIST, n))
                continue
            good[host] = cells[1]
            if cells[1].startswith("not asked:"):
                if len(cells[1]) < 20:
                    wrong.append("%s:%d: %s: say why it is not asked" % (LIST, n, host))
                continue
            for row in cells[1].split(";"):
                if row.strip() not in titles:
                    wrong.append('%s:%d: %s points at "%s", and no row of that name is on %s' % (LIST, n, host, row.strip(), PAGE))
    return good, wrong


def allowed(host, good):
    return host in good or any(g.startswith("*.") and host.endswith(g[1:]) for g in good)


def main(argv):
    root = argv[argv.index("--root") + 1] if "--root" in argv else os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    named = hosts(root)
    good, wrong = listed(root)
    if "--places" in argv:
        for h in sorted(named):
            print("%s\n    %s" % (h, "\n    ".join(named[h])))
    new = sorted(h for h in named if not allowed(h, good))
    for h in new:
        print("NEW HOST %s, named at %s" % (h, ", ".join(named[h][:5])))
    for w in wrong:
        print("LIST " + w)
    for g in sorted(good):
        if not any(allowed(h, {g: ""}) for h in named):
            print("note: %s is on the list, but the code names it no more" % g)
    if new:
        print("\nSay on %s what is sent there and when, then add the host to %s." % (PAGE, LIST))
    if new or wrong:
        print("FAILED: %d host(s) not on the list, %d fault(s) in the list" % (len(new), len(wrong)))
        return 1
    print("OK  %d outside hosts named in the code, all on the list (hosts made at run time or typed are not seen)" % len(named))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
