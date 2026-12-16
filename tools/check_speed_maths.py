#!/usr/bin/env python3
"""STU-8e: speed maths go through PreviewClock, and play goes through the player manager.

Two kinds of line are counted in Studio's code:

  speed   a time multiplied or divided by a clip's speed by hand ("pos / speed", "ms * clip.getSpeedMultiplier()").
          Each one is a place where film time and timeline time can be mixed up: STU-8e found three (a sped-up loop's
          playhead two seconds ahead, its stored time half the playhead, a layer move resuming half-way). The one
          home for these conversions is model/PreviewClock (editorMs, clipMediaMs, seekMediaMs).
  play    a player told to play directly (".play()" or "setPlayWhenReady(true)" on anything but playerManager).
          STU-8d: players that played on after the user's pause (the old player under the engine, a transition's
          second player). The one owner of play is the player manager and its PlayIntent.

Many counted lines are older than this rule, so this is a RATCHET: each file keeps its 12-16 count in
tools/speed_maths_baseline.json and may only go down. A new file starts at 0.

    python -B tools/check_speed_maths.py             # fails if a file has more than its baseline
    python -B tools/check_speed_maths.py --list      # every counted line, file:line
    python -B tools/check_speed_maths.py --update    # after you REMOVED some: lower the baseline
    python -B tools/check_speed_maths.py --selftest  # a planted line of each kind is caught
"""
import json
import os
import re
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
BASE = os.path.join(ROOT, "tools", "speed_maths_baseline.json")
ROOM = "app/src/main/java/com/fadcam/ui/faditor"
HOME = {"app/src/main/java/com/fadcam/ui/faditor/model/PreviewClock.java"}

SPEEDISH = r"(?:\w+\.)*(?:getSpeedMultiplier\(\)|getSpeed\(\)|\w*[sS]peed\w*)"
SPEED = re.compile(r"[*/]\s*\(?\s*(?:\(\s*(?:double|float|long)\s*\)\s*)?" + SPEEDISH + r"(?![\w(])"
                   r"|" + SPEEDISH + r"\s*\)?\s*\*\s*\(?\s*\w*(?:[mM]s|[uU]s|[pP]os|[tT]ime)\w*\b")
PLAY = re.compile(r"(\w+)\s*\.\s*(?:play\(\)|setPlayWhenReady\(\s*true\s*\))")
OWNER = {"playerManager", "this", "super"}


def code_of(line):
    s = line.split("//")[0]
    t = s.strip()
    if t.startswith(("*", "/*")):
        return ""
    return re.sub(r'"(?:[^"\\]|\\.)*"', '""', s)


def counted(text):
    out = []
    for n, line in enumerate(text.split("\n"), 1):
        c = code_of(line)
        if not c:
            continue
        if SPEED.search(c):
            out.append(("speed", n, line.strip()))
        for m in PLAY.finditer(c):
            if m.group(1) not in OWNER:
                out.append(("play", n, line.strip()))
    return out


def scan():
    res = {}
    for d, _, files in os.walk(os.path.join(ROOT, ROOM)):
        for f in files:
            if not f.endswith(".java"):
                continue
            p = os.path.join(d, f)
            rel = os.path.relpath(p, ROOT).replace("\\", "/")
            if rel in HOME:
                continue
            hits = counted(open(p, encoding="utf-8", errors="replace").read())
            if hits:
                res[rel] = hits
    return res


def selftest():
    base = "class A {\n  long f(Clip c, long pos) {\n    return pos;\n  }\n}\n"
    planted = {
        "speed": "class A {\n  long f(Clip c, long pos) {\n    float speed = c.getSpeedMultiplier();\n    return (long) (pos / speed);\n  }\n}\n",
        "speed2": "class A {\n  long f(Clip c, long ms) {\n    return (long) (ms * c.getSpeedMultiplier());\n  }\n}\n",
        "play": "class A {\n  void f() {\n    player.play();\n  }\n}\n",
        "play2": "class A {\n  void f() {\n    exo.setPlayWhenReady(true);\n  }\n}\n",
    }
    allowed = "class A {\n  void f() {\n    playerManager.play();\n    // pos / speed in a comment\n    String s = \"x / speed\";\n  }\n}\n"
    ok = len(counted(base)) == 0 and len(counted(allowed)) == 0
    for k, t in planted.items():
        got = counted(t)
        print("selftest %-6s caught %d" % (k, len(got)))
        ok = ok and len(got) == 1
    print("selftest: clean code 0, allowed code %d" % len(counted(allowed)))
    print("SELFTEST " + ("PASS" if ok else "FAIL"))
    return 0 if ok else 1


def main():
    if "--selftest" in sys.argv:
        return selftest()
    res = scan()
    counts = {k: len(v) for k, v in sorted(res.items())}
    if "--list" in sys.argv:
        for f, hits in sorted(res.items()):
            for kind, n, line in hits:
                print("%s:%d [%s] %s" % (f, n, kind, line[:140]))
        print("%d lines in %d files" % (sum(counts.values()), len(counts)))
        return 0
    base = json.load(open(BASE, encoding="utf-8")) if os.path.exists(BASE) else {}
    if "--update" in sys.argv:
        new = {f: min(c, base.get(f, c)) if f in base else c for f, c in counts.items()}
        if os.path.exists(BASE) and any(c > base.get(f, 0) for f, c in counts.items()):
            print("refused: a file is OVER its baseline; remove the new lines instead of raising it")
            return 1
        json.dump(new, open(BASE, "w", encoding="utf-8", newline="\n"), indent=1, sort_keys=True)
        open(BASE, "a", encoding="utf-8", newline="\n").write("\n")
        print("baseline: %d lines in %d files" % (sum(new.values()), len(new)))
        return 0
    over = [(f, c, base.get(f, 0)) for f, c in counts.items() if c > base.get(f, 0)]
    for f, c, b in over:
        print("FAIL %s: %d hand speed-maths / direct play lines, baseline %d" % (f, c, b))
        for kind, n, line in res[f]:
            print("   %s:%d [%s] %s" % (f, n, kind, line[:140]))
    print("speed maths lint: %d lines in %d files (baseline %d); %s"
          % (sum(counts.values()), len(counts), sum(base.values()), "FAIL" if over else "PASS"))
    print("Use PreviewClock (editorMs, clipMediaMs, seekMediaMs) for film/timeline time, and playerManager to play.")
    return 1 if over else 0


if __name__ == "__main__":
    sys.exit(main())
