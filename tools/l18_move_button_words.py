#!/usr/bin/env python3
"""One-off (job 20, run 47243771346): move dialog button words typed in Java/Kotlin into string resources and call the
setXButton(int resId, ...) overload, which needs no Context. Kept for reuse. Run from the repo root."""
import os, re, sys
ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import check_hardcoded_english as c
RX = re.compile(r'\.(setPositiveButton|setNegativeButton|setNeutralButton)\(\s*"((?:[^"\\]|\\u[0-9a-fA-F]{4})*)"')
APP = ("app/src/main/java", "R.string.", "app/src/main/res/values/strings_button_words.xml", "btn_")
JB = ("joybrush-android/src/main", "cc.joycreator.joybrush.android.R.string.", "joybrush-android/src/main/res/values/strings_jb_buttons.xml", "jb_btn_")
def plain(s): return re.sub(r'\\u([0-9a-fA-F]{4})', lambda m: chr(int(m.group(1), 16)), s)
def slug(t): return re.sub(r'[^a-z0-9]+', '_', re.sub(r'[^\w ]', '', t.lower())).strip('_')[:30] or 'x'
def xml(t): return t.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;').replace("'", "\\'")
for base, rprefix, xmlpath, kp in (APP, JB):
    found = {}
    for dp, _, fs in os.walk(os.path.join(ROOT, base)):
        for f in fs:
            if not f.endswith((".java", ".kt")): continue
            p = os.path.join(dp, f); rel = os.path.relpath(p, ROOT).replace(os.sep, "/")
            if rel.endswith(c.EXEMPT): continue
            out = []; changed = False
            for line in open(p, encoding="utf-8").read().split("\n"):
                m = RX.search(line)
                if m and c.count_line(line) and re.search(r'[A-Za-z]', plain(m.group(2))) and not line.strip().startswith("//"):
                    text = plain(m.group(2)); key = kp + slug(text); found[key] = text
                    line = line[:m.start(2) - 1] + rprefix + key + line[m.end(2) + 1:]; changed = True
                out.append(line)
            if changed: open(p, "w", encoding="utf-8").write("\n".join(out))
    if found:
        body = "".join('    <string name="%s">%s</string>\n' % (k, xml(v)) for k, v in sorted(found.items()))
        open(os.path.join(ROOT, xmlpath), "w", encoding="utf-8").write(
            '<?xml version="1.0" encoding="utf-8"?>\n<!-- L18 (job 20): dialog button words that were typed in code. English; other languages fall back. -->\n<resources>\n' + body + '</resources>\n')
        print(xmlpath, len(found))
