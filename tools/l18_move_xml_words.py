#!/usr/bin/env python3
"""Move words typed into XML layouts into res/values/strings_layout_words.xml (L18, job 20).

    python -B tools/l18_move_xml_words.py            # rewrite layouts, write the strings file
Keys are lx_<layout>_<words>; the same words in the same layout share a key. English only: other
languages fall back to English until translated (tools/check_strings.py reports them as MISSING)."""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_hardcoded_english as c

OUT = os.path.join(c.ROOT, "app/src/main/res/values/strings_layout_words.xml")
strings = {}

def key_for(layout, value):
    words = re.sub("[^a-z0-9]+", "_", re.sub("&#?\\w+;", " ", value).lower()).strip("_")[:28].strip("_")
    base = "lx_%s_%s" % (re.sub("[^a-z0-9]+", "_", layout.lower()).strip("_"), words or "text")
    k, i = base, 2
    while k in strings and strings[k] != value:
        k, i = "%s_%d" % (base, i), i + 1
    return k

def esc(v):
    return v.replace("'", "\\'")

def fix(path, text):
    layout = os.path.splitext(os.path.basename(path))[0]
    if "layout-land" in path: layout += "_land"
    def sub(m):
        if not c.xml_literal_is_words(m.group(2)):
            return m.group(0)
        k = key_for(layout, m.group(2))
        strings[k] = m.group(2)
        return 'android:%s="@string/%s"' % (m.group(1), k)
    lines = []
    for line in text.split("\n"):
        lines.append(line if "L18-ok" in line else c.XML_ATTR.sub(sub, line))
    return "\n".join(lines)

for d in c.XML_DIRS:
    for dp, _, files in os.walk(os.path.join(c.ROOT, d)):
        rel_dir = os.path.relpath(dp, c.ROOT).replace(os.sep, "/")
        if "/res/values" in rel_dir or "/res/raw" in rel_dir: continue
        for f in sorted(files):
            if not f.endswith(".xml"): continue
            p = os.path.join(dp, f)
            t = open(p, encoding="utf-8").read()
            n = fix(p, t)
            if n != t: open(p, "w", encoding="utf-8").write(n)

with open(OUT, "w", encoding="utf-8") as fh:
    fh.write('<?xml version="1.0" encoding="utf-8"?>\n<!-- L18 (job 20): words that were typed straight into layouts. English; other languages fall back. -->\n<resources>\n')
    for k in sorted(strings):
        fh.write('    <string name="%s"%s>%s</string>\n' % (k, ' formatted="false"' if "%" in strings[k] else "", esc(strings[k])))
    fh.write('</resources>\n')
print(len(strings), "strings")
