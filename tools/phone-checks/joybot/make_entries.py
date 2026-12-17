"""Make the Joybot closeout phone-queue entries (12-17) from the templates beside this file.

usage: python -B make_entries.py <apk path> <build sha> <out dir> [bot2a parts]
Writes into <out dir>: bot2a-help-sweep-p<N>.ps1 (the help sweep, split to stay under the queue's 30 minutes),
bridge-checks.ps1 (BOT4-i, BOT4-e, BOT4-g), looks-checks.ps1 (BOT2-c, BOT5-c, BOT5-d, BOT2-f), live-checks.ps1.
Paths point at this worktree's tools\\phone.ps1 and jb-lib.ps1. No key or serial goes into any file.
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))


def win(p):
    return os.path.abspath(p).replace("/", "\\")


def ps_quote(s):
    return "'" + s.replace("'", "''") + "'"


def fill(tpl, apk, sha, extra=None):
    with open(os.path.join(HERE, tpl), encoding="utf-8") as f:
        body = f.read()
    subs = {"__PH__": win(os.path.join(ROOT, "tools", "phone.ps1")), "__APK__": win(apk), "__SHA__": sha,
            "__LIB__": win(os.path.join(HERE, "jb-lib.ps1")),
            "__ASSETS__": win(os.path.join(ROOT, "tools", "cloud", "emulator", "assets", "sprite_fx"))}
    subs.update(extra or {})
    for k, v in subs.items():
        body = body.replace(k, v)
    return body


def write(out, name, body):
    path = os.path.join(out, name)
    with open(path, "w", encoding="utf-8-sig", newline="\r\n") as f:
        f.write(body.replace("\r\n", "\n"))
    print(path)


def main():
    apk, sha, out = sys.argv[1:4]
    parts = int(sys.argv[4]) if len(sys.argv) > 4 else 3
    os.makedirs(out, exist_ok=True)
    cases = []
    with open(os.path.join(ROOT, "tools", "jvm-harness", "help_sweep_cases.txt"), encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\r\n")
            if line and not line.startswith("#") and "\t" in line:
                t, q = line.split("\t", 1)
                cases.append((t.strip(), q.strip()))
    size = (len(cases) + parts - 1) // parts
    for p in range(parts):
        chunk = cases[p * size:(p + 1) * size]
        qs = ",\n".join("  @(%s, %s)" % (ps_quote(t), ps_quote(q)) for t, q in chunk)
        write(out, "bot2a-help-sweep-p%d.ps1" % (p + 1),
              fill("bot2a_help_sweep.template.ps1", apk, sha, {"__PART__": "%d/%d" % (p + 1, parts), "__QS__": qs}))
    for tpl, name in [("bridge_checks.template.ps1", "bridge-checks.ps1"), ("looks_checks.template.ps1", "looks-checks.ps1"),
                      ("live_checks.template.ps1", "live-checks.ps1")]:
        if os.path.exists(os.path.join(HERE, tpl)):
            write(out, name, fill(tpl, apk, sha))


if __name__ == "__main__":
    main()
