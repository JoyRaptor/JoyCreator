#!/usr/bin/env python3
"""Checks the Remote browser page (app/src/main/assets/web): all words in strings.js, a hover label on every control.

Fails (exit 1) when:
  - a key used by index.html (data-s, data-s-label, data-s-ph) or remote.js (T('key')) is missing from strings.js,
  - a button, input, video or select in index.html has no data-s-label / aria-label / title,
  - remote.js sets visible text from a plain English literal (words must come from T()),
  - index.html has visible English text outside data-s elements.
Run with `--selftest` to plant each fault in memory and prove each check can fail.
"""
import re
import sys
from pathlib import Path

WEB = Path(__file__).resolve().parent.parent / "app/src/main/assets/web"
DYNAMIC = (["lens." + k for k in ("front", "wide", "tele", "ultra", "unknown")]
           + ["chat.reply_" + k for k in ("quality", "alarm", "status", "camera", "password", "trust")])


def keys_defined(strings_js):
    return set(re.findall(r"^\s*'([a-z_.]+)'\s*:", strings_js, re.M))


def problems(html, js, strings_js):
    out = []
    defined = keys_defined(strings_js)
    used = set(re.findall(r'data-s(?:-label|-ph)?="([^"]+)"', html)) | {k for k in re.findall(r"\bT\('([^']+)'", js) if not k.endswith((".", "_"))} | set(DYNAMIC)
    for k in sorted(used - defined):
        out.append("missing string key: " + k)
    for m in re.finditer(r"<(button|input|video|select|textarea)\b([^>]*)>", html):
        attrs = m.group(2)
        if 'type="checkbox"' in attrs or 'type="hidden"' in attrs:
            if "data-s-label" in attrs or "aria-label" in attrs:
                continue
        if not re.search(r'data-s-label=|aria-label=|\btitle=', attrs):
            out.append("control without a hover label: " + m.group(0)[:80])
    for m in re.finditer(r"textContent\s*=\s*'([^']*[A-Za-z]{3,}[^']*)'", js):
        out.append("English literal in remote.js: " + m.group(1))
    for m in re.finditer(r"alert\(\s*'|confirm\(\s*'", js):
        out.append("English literal in dialog call")
    body = re.sub(r"<script.*?</script>|<style.*?</style>|<title>.*?</title>", "", html, flags=re.S)
    for m in re.finditer(r">([^<>]*[A-Za-z]{3,}[^<>]*)<", body):
        text = m.group(1).strip()
        if text and not text.startswith("<!--") and "-->" not in text and "<!--" not in text:
            out.append("visible English text in index.html: " + text[:60])
    return out


def selftest(html, js, strings_js):
    faults = {
        "missing key": (html, js, strings_js.replace("'rec.start':", "'rec.startx':")),
        "label removed": (html.replace(' data-s-label="torch"', ""), js, strings_js),
        "english literal": (html, js + "\nx.textContent = 'Hello there';", strings_js),
        "visible text": (html.replace('<h2 data-s="panel.title"></h2>', "<h2>Settings</h2>"), js, strings_js),
    }
    bad = 0
    for name, args in faults.items():
        if problems(*args):
            print("fault caught: " + name)
        else:
            print("FAULT NOT CAUGHT: " + name)
            bad = 1
    return bad


def main():
    html = (WEB / "index.html").read_text(encoding="utf-8")
    js = (WEB / "js/remote.js").read_text(encoding="utf-8")
    strings_js = (WEB / "js/strings.js").read_text(encoding="utf-8")
    if "--selftest" in sys.argv:
        sys.exit(selftest(html, js, strings_js))
    found = problems(html, js, strings_js)
    for p in found:
        print("PROBLEM: " + p)
    print(("FAIL" if found else "PASS") + " check_remote_page")
    sys.exit(1 if found else 0)


if __name__ == "__main__":
    main()
