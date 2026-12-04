#!/usr/bin/env python3
"""L18 ratchet: user-visible English typed straight into Java/Kotlin must not GROW.

Counts, per file, the lines that put a quoted literal with a letter in it straight on screen:
  Toast.makeText(x, "literal" ...), .setText("literal"), .setTitle/.setMessage/.setHint("literal")
  and setContentDescription("literal"). A literal with no letter in it (a symbol, a number) is ignored.

The sweep that moves the existing ones into strings.xml (and their 11 translations) is a big job
(885 at the 11-13 audit); this stops it getting bigger while it waits. Run:

    python -B tools/check_hardcoded_english.py            # fails if a file has more than its baseline
    python -B tools/check_hardcoded_english.py --update   # after you REMOVED some: lower the baseline

The baseline is tools/hardcoded_english_baseline.json. A line that must stay as typed (a placeholder like "██ MB", an example text, a key format) carries a
"// L18-ok: why" comment and is not counted. A new file starts at 0: put its words in
res/values/strings_<area>.xml instead.
"""
import json
import os
import re
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
BASE = os.path.join(ROOT, "tools", "hardcoded_english_baseline.json")
DIRS = ["app/src/main/java", "joybrush-android/src/main"]
LIT = '"[^"\\\\]*[A-Za-z][^"\\\\]*"'
PATS = [
    re.compile('Toast\\.makeText\\([^,]+,\\s*' + LIT),
    re.compile('\\.setText\\(\\s*' + LIT + '\\s*\\)'),
    re.compile('\\.(setTitle|setMessage|setHint|setContentDescription)\\(\\s*' + LIT + '\\s*\\)'),
    # job 20 (47243771346): dialog button words, tooltips and subtitles, and a typed phrase joined to a value
    re.compile('\\.(setPositiveButton|setNegativeButton|setNeutralButton|setSubtitle|setTooltipText)\\(\\s*' + LIT),
    re.compile('\\.setText\\(\\s*"[^"\\\\]*[A-Za-z]{3,}[^"\\\\]*"\\s*\\+'),
]


# Developer-only screens (reached from a debug menu, never by a person using the app): English is fine there.
EXEMPT = (
    "cc/joycreator/textlab/TextLabDebugActivity.java",
    "com/fadcam/ui/faditor/avatar/face/FaceBenchActivity.java",
    "com/fadcam/ui/faditor/waveform/WaveformDebugActivity.java",
)
ICON = re.compile('^[a-z][a-z0-9_]*$')   # "stop", "volume_off", "filter_list": a Material icon name, not words


def is_words(rx, line):
    """True when the line puts real words on screen. An all-lowercase-underscore literal is an icon ligature."""
    m = rx.search(line)
    if not m:
        return False
    lit = re.search('"([^"\\\\]*)"', m.group(0))
    return not (lit and ICON.match(lit.group(1)))


def count_line(line):
    """1 when one line of Java/Kotlin puts typed words on screen, else 0 (comments and L18-ok lines are skipped)."""
    if line.strip().startswith(("//", "*", "/*")) or "L18-ok" in line:
        return 0
    return 1 if any(is_words(r, line) for r in PATS) else 0


# XML layouts (L18 follow-on, job 20): android:text / hint / contentDescription / tooltipText typed straight into a layout.
XML_ATTR = re.compile('\\bandroid:(text|hint|contentDescription|tooltipText|title)="([^"]*)"')
XML_DIRS = ["app/src/main/res", "joybrush-android/src/main/res"]
WORDS = re.compile('[A-Za-z]{4,}')        # real words have a run of letters; "1.0x", "0 MB", "m • s" do not


def xml_literal_is_words(value):
    """True when an XML attribute value is words a person reads (not an @string, an icon name, a URL or a path)."""
    v = value.strip()
    if not v or v[0] in "@?" or v.startswith(("http://", "https://", "/")):
        return False
    if ICON.match(v):
        return False
    return bool(WORDS.search(v))


def count_xml(text):
    """Lines of one layout file that put real words on screen as a typed literal."""
    n = 0
    for line in text.splitlines():
        if "L18-ok" in line:
            continue
        if any(xml_literal_is_words(m.group(2)) for m in XML_ATTR.finditer(line)):
            n += 1
    return n


def count_xml_tree():
    out = {}
    for d in XML_DIRS:
        for dp, _, files in os.walk(os.path.join(ROOT, d)):
            rel_dir = os.path.relpath(dp, ROOT).replace(os.sep, "/")
            if "/res/values" in rel_dir or "/res/raw" in rel_dir:
                continue
            for f in files:
                if not f.endswith(".xml"):
                    continue
                p = os.path.join(dp, f)
                with open(p, encoding="utf-8", errors="replace") as fh:
                    n = count_xml(fh.read())
                if n:
                    out[os.path.relpath(p, ROOT).replace(os.sep, "/")] = n
    return out


def count():
    out = {}
    for d in DIRS:
        for dp, _, files in os.walk(os.path.join(ROOT, d)):
            for f in files:
                if not f.endswith((".java", ".kt")):
                    continue
                p = os.path.join(dp, f)
                rel = os.path.relpath(p, ROOT).replace(os.sep, "/")
                if rel.endswith(EXEMPT):
                    continue
                n = 0
                with open(p, encoding="utf-8", errors="replace") as fh:
                    for line in fh:               # L18-ok lines (placeholder, example, format) are skipped inside count_line
                        n += count_line(line)
                if n:
                    out[rel] = n
    out.update(count_xml_tree())
    return out


def main():
    now = count()
    if "--update" in sys.argv:
        with open(BASE, "w", encoding="utf-8") as fh:
            json.dump(dict(sorted(now.items())), fh, indent=1)
            fh.write("\n")
        print("baseline written: %d files, %d lines" % (len(now), sum(now.values())))
        return 0
    base = json.load(open(BASE, encoding="utf-8")) if os.path.exists(BASE) else {}
    bad = [(f, n, base.get(f, 0)) for f, n in sorted(now.items()) if n > base.get(f, 0)]
    if bad:
        print("FAIL: more hard-coded English than the baseline (put the words in res/values/strings_*.xml):")
        for f, n, b in bad:
            print("  %s: %d (baseline %d)" % (f, n, b))
        return 1
    shrunk = sum(base.get(f, 0) - now.get(f, 0) for f in base if now.get(f, 0) < base[f])
    print("ok: %d lines in %d files%s" % (sum(now.values()), len(now),
          "; %d fewer than the baseline: run with --update to lock that in" % shrunk if shrunk else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
