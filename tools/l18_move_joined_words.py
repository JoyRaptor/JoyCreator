#!/usr/bin/env python3
"""One-off (job 20, run 47243771346): `v.setText("Words " + value + " more");` and `v.setTooltipText("Words");` on ONE
line become `v.getContext().getString(R.string.key, value)` with the words in strings_joined_words.xml. Kept for reuse."""
import os, re, sys
ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import check_hardcoded_english as c
OUT = os.path.join(ROOT, "app/src/main/res/values/strings_joined_words.xml")
CALL = re.compile(r'(\b\w+)\.(setText|setTooltipText)\((.*)\);(\s*//.*)?$')
def plain(s): return re.sub(r'\\u([0-9a-fA-F]{4}))', lambda m: chr(int(m.group(1), 16)), s) if False else re.sub(r'\\u([0-9a-fA-F]{4})', lambda m: chr(int(m.group(1), 16)), s)
def split_plus(s):
    parts, depth, cur, q, i = [], 0, "", False, 0
    while i < len(s):
        ch = s[i]
        if q:
            cur += ch
            if ch == "\\": cur += s[i + 1]; i += 1
            elif ch == '"': q = False
        elif ch == '"': q = True; cur += ch
        elif ch in "([": depth += 1; cur += ch
        elif ch in ")]": depth -= 1; cur += ch
        elif ch == "+" and depth == 0: parts.append(cur.strip()); cur = ""
        else: cur += ch
        i += 1
    parts.append(cur.strip()); return parts
def slug(t): return re.sub(r'[^a-z0-9]+', '_', t.lower()).strip('_')[:34] or 'x'
def xml(t): return t.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;').replace("'", "\\'")
found = {}
for d in c.DIRS:
    for dp, _, fs in os.walk(os.path.join(ROOT, d)):
        for f in fs:
            if not f.endswith(".java") or not dp.startswith(os.path.join(ROOT, "app")): continue
            p = os.path.join(dp, f)
            if p.endswith(c.EXEMPT): continue
            lines = open(p, encoding="utf-8").read().split("\n"); ch = False
            for i, line in enumerate(lines):
                if not c.count_line(line): continue
                m = CALL.search(line.strip()) if "(" in line else None
                if not m: continue
                parts = split_plus(m.group(3))
                if not parts[0].startswith('"'): continue
                fmt, args = "", []
                for part in parts:
                    if re.fullmatch(r'"(?:[^"\\]|\\.)*"', part):
                        fmt += plain(part[1:-1].replace('\\"', '"').replace("\\'", "'")).replace('%', '%%')
                    else:
                        args.append(part); fmt += "%%%d$s" % len(args)
                key = "jw_" + slug(re.sub(r'%\d\$s', ' ', fmt)); found[key] = fmt
                call = "%s.getContext().getString(com.fadcam.R.string.%s%s)" % (m.group(1), key, "".join(", " + a for a in args))
                new = line[:line.index(m.group(1) + "." + m.group(2) + "(", line.find(m.group(1) + "." + m.group(2)) )] if False else line
                head = line.split(m.group(1) + "." + m.group(2) + "(")[0]
                lines[i] = head + "%s.%s(%s);%s" % (m.group(1), m.group(2), call, m.group(4) or ""); ch = True
            if ch: open(p, "w", encoding="utf-8").write("\n".join(lines))
open(OUT, "w", encoding="utf-8").write('<?xml version="1.0" encoding="utf-8"?>\n<!-- L18 (job 20): words that were joined to a value in code; now %1$s fill-ins. English; other languages fall back. -->\n<resources>\n' + "".join('    <string name="%s">%s</string>\n' % (k, xml(v)) for k, v in sorted(found.items())) + '</resources>\n')
print(len(found))
