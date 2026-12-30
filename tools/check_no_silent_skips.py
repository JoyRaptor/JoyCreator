#!/usr/bin/env python3
"""A test that leaves work out says so in one agreed way, and is on a written list.

The older app's half of the Wikipedia card test was left out on GitHub on every run and still counted as passed, so nobody saw
that it had stopped compiling. A test may leave work out only by printing, at the start of a line,

    NOT RUN: <what>: <why>

in plain words written out in the script, and by standing in tools/jvm-harness/not-run.txt with the same two. A runner that did
nothing at all then exits 77; one that did the rest exits 0. run-studio-all.sh and tools/cloud/run-tests.sh count the first as
"not run" and the second as "partly run", never as passed.

Every other way out is named here and fails: another wording (SKIP, NOT CHECKED ...), an early `exit 0`, a test run that ends in
`|| true`, a tool, file or old commit that is looked for and whose absence is not told, a variable of the machine that switches a
test off, a test framework's own skip. ALLOWED holds what looks like one and is none, each with why.
A second thing it names, "answer lost": a runner whose test can print FAIL while the runner itself answers well, because the test's
answer is not looked at (more commands follow, or `| tail` stands behind it), or because the last word is an echo. And "says FAIL
only": a test program that prints FAIL and has no way to end with a failure.
It reads the lines, not the programs: a skip built in a way it does not know still gets past it.
Usage: python -B tools/check_no_silent_skips.py            (exit 0 = none)
"""
import glob
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LIST = "tools/jvm-harness/not-run.txt"
WHERE = ["tools/jvm-harness/**/*", "tools/*-tests/**/*", "tools/cloud/*.sh", "tools/cloud/junit_summary.py", "tools/motionref/**/*", "tools/check_*.py",
         "tools/test_*.py", "tools/play/test_*.py", "joybrush/tools/gl_checks*.js", "joybrush/*/src/*Test/**/*",
         "joybrush-android/src/test/**/*", "app/src/test/**/*", "studiokit/src/test/**/*"]
KINDS = (".sh", ".py", ".java", ".kt", ".js", ".mjs")
# These speak about skips because skips are what they test.
ABOUT_SKIPS = {"tools/check_no_silent_skips.py", "tools/test_check_no_silent_skips.py", "tools/jvm-harness/run-notrun.sh"}
WIKI = "a real one: the branch surface/hunt-wiki makes it fetch its old commit or fail; take this off when that is in"
# (file, shape) -> why it leaves nothing out.
ALLOWED = {
    ("tools/cloud/gradlew-retry.sh", "exit 0"): "Gradle passed; there is nothing to run again",
    ("tools/jvm-harness/joybot-bench/compile-app.sh", "exit 0"): "the classes of this very commit are there already",
    ("tools/jvm-harness/run-preview-parity.sh", "exit 0"): "the end, after both checks passed",
    ("tools/jvm-harness/preview_parity_lint.py", "exit 0"): "the planted fault was caught, which is what was asked",
    ("tools/jvm-harness/run-reversebake.sh", "exit 0"): "the end, after the test and its planted fault",
    ("tools/jvm-harness/run-studio-all.sh", "wording"): "it tells what a suite said",
    ("tools/jvm-harness/run-debuglog.sh", "|| true"): "advice about a word list, no test; the test of it follows and can fail",
    ("tools/jvm-harness/joybot-bench/src/JoybotBench.java", "exit 0"):
        "a real one: the bench answers well whatever its tasks did, and GitHub lists its FAIL lines under a PASS. Its time limits "
        "(60 and 90 s a task) turn single tasks red on a busy machine, so making it count is a decision of its own",
    ("tools/jvm-harness/run-wikicard.sh", "wording"): WIKI,
    ("tools/jvm-harness/run-wikicard.sh", "missing and not told"): WIKI,
}

SAYS = r"(?:echo|printf|print\(|println\(|console\.log\()\s*(?:-\w+\s+)?f?[\"']?\s*"
WORDING = re.compile(SAYS + r"(?:skip|not (?:run|checked|complete|tested)\b)", re.I)
AGREED = re.compile(r"[\"']NOT RUN: ([^:\"'$%{}\\]+): ([^\"$%{}\\]+)[\"']")
RUNS = re.compile(r"(?:^|[\s;&{(])(?:java|javac|python3?|node|bash|harness|\"\$(?:PY|GLSLC|NODE)\")\s|\bTESTS=")
LOOKED_UP = re.compile(r"^\s*(\w+)=.*(?:command -v|\$\(which |\$\(find_)")
ENDS_WELL = re.compile(r"(?:^|[\s;&|{])(?:exit 0|exit \"?\$|return 0|continue)\b|(?:^|[\s;&|{])exit\s*(?:;|$)")
STARTS = re.compile(r"(?:\w+=\S+ +)*(?:exec )?(?:java|python3?|node|bash|\"\$(?:PY|NODE|JAVA)\"|\$PY)\s")
PIPED = re.compile(r"[^|]\|\s*(?:tail|head|sed|tee|cat|tr|cut|grep(?! -q))\b")
TOLD = re.compile(r"NOT RUN: |FAIL|\bexit [1-9]|\breturn [1-9]|\b(?:bad|fail|failed|RC|rc)=")


def shell(lines):
    """(line number, shape) of each way out in a shell script."""
    found = []
    tools = {m.group(1) for l in lines for m in [LOOKED_UP.match(l)] if m} | {"GLSLC"}
    there = r"command -v|\bwhich |git cat-file|git rev-parse|\[ (?:! )?-[efdx] |\[ -[nz] \"\$\{?(?:%s)\b" % "|".join(sorted(tools))
    for i, line in enumerate(lines):
        code = line.strip()
        if not code or code.startswith("#"):
            continue
        bare = re.sub(r"'[^']*'|\"[^\"$]*\"", '""', code)
        told = any("NOT RUN: " in l for l in lines[max(0, i - 3):i + 1])
        if re.search(r"(?:^|[\s;&|{])exit 0\b", bare) and not told:
            found.append((i, "exit 0"))
        if re.search(r"(?:^|[\s;&{(])(?:java|javac|python3?|node|bash|\"\$PY\")\s.*\|\| *(?:true|:)(?:\W|$)", code):
            found.append((i, "|| true"))
        if not re.search(there, code):
            continue
        if re.match(r"(?:el)?if\b", code):
            present, absent, side, depth = [], [], 0, 0
            first, _, rest = code.partition("then")
            for l in [s.strip() for x in [rest] + lines[i + 1:] for s in x.split(";")]:
                if depth == 0 and re.match(r"(?:fi|elif)\b", l):
                    break
                if depth == 0 and re.match(r"else\b", l):
                    side = 1
                    l = l[4:]
                depth += len(re.findall(r"^if\b", l)) - len(re.findall(r"^fi\b", l))
                (absent if side else present).append(l)
                if depth < 0:
                    break
            if re.search(r"if !|\[ ! |\[ -z ", first):
                missing = "\n".join(present)
                bad = any(ENDS_WELL.search(l) for l in present) and not TOLD.search(missing)
            else:
                missing = "\n".join(absent)
                bad = any(RUNS.search(l) for l in present) and not TOLD.search(missing)
            if bad:
                found.append((i, "missing and not told"))
        else:
            m = re.search(r"(?:%s).*?&&(.*)" % there, code)
            if m and not re.search(r"\[ ! |\[ -z ", code) and RUNS.search(" " + m.group(1)) and (i, "|| true") not in found and not TOLD.search(m.group(1)):
                found.append((i, "missing and not told"))
            m = re.search(r"(?:%s).*?\|\|(.*)" % there, code)
            if m and ENDS_WELL.search(m.group(1)) and "exit 0" not in m.group(1) and not TOLD.search(m.group(1)):
                found.append((i, "missing and not told"))
    return found


def unheard(lines):
    """(line number, shape) of each test whose failure the runner does not pass on: it prints FAIL and still answers well."""
    text = "\n".join(lines)
    if re.search(r"^\s*set -\w*e", text, re.M) and "pipefail" in text:
        return []
    strict = re.search(r"^\s*set -\w*e", text, re.M)
    found, whole, start = [], [], None
    for i, line in enumerate(lines):                       # one entry for a command that runs over several lines
        if start is None and (not line.strip() or line.strip().startswith("#")):
            continue
        if start is None:
            start, code = i, ""
        code += " " + line.strip().rstrip("\\").strip()
        if not line.rstrip().endswith("\\"):
            whole.append((start, code.strip()))
            start = None
    for k, (i, code) in enumerate(whole):
        rest = [c for _, c in whole[k + 1:]]
        code = re.sub(r"\s#\s.*$", "", code)
        if not STARTS.match(code) or re.search(r"--version|(?:>|>>) *\S+ *&$", code):
            continue
        if PIPED.search(code) and "pipefail" not in text and not (rest and "PIPESTATUS" in rest[0]) and "PIPESTATUS" not in code:
            found.append((i, "answer lost"))
            continue
        if strict or re.search(r"\|\||&&|\$\?|^exec ", code):
            continue
        while rest and re.match(r"(?:else|elif|fi|;;|esac)\b|;;", rest[0]):    # the end of an if, or its other side: go on after it
            if re.match(r"el", rest[0]):
                while rest and not re.match(r"fi\b", rest[0]):
                    rest = rest[1:]
            rest = rest[1:]
        if rest and not re.match(r"\}", rest[0]) and "$?" not in rest[0]:
            found.append((i, "answer lost"))
    kept = set(re.findall(r"\b(fail|failed|fails|bad|rc|RC|status|FAIL|BAD)=(?:1\b|\$\(\()", text))
    if kept and whole:
        last = whole[-1][1]
        if re.match(r"(?:echo|printf)\b", last) and not re.search(r"\[ [^\]]*\]\s*(?:$|;\s*exit)|\bexit\b", re.sub(r"\"[^\"]*\"", '""', last)):
            if not any(re.search(r"\bexit \"?\$\{?%s\b|\[ \"?\$\{?%s\b.*exit [1-9]" % (v, v), text) for v in kept):
                found.append((whole[-1][0], "answer lost"))
    return found


def program(lines, kind):
    """The same for Python, Java, Kotlin and JavaScript."""
    found = []
    from_machine = set()
    for l in lines:
        from_machine |= set(re.findall(r"(\w+)\s*=\s*(?:System\.getenv\(\"|os\.environ\.get\(|shutil\.which\(|process\.env\.)", l))
    absent = [r"(?:not |!)\s*(?:shutil\.which\(|\w*[fF]fmpeg\b|\w*[fF]fprobe\b|has\w*\()", r"except (?:ImportError|ModuleNotFoundError)"]
    if from_machine:
        names = "|".join(sorted(from_machine))
        absent += [r"\b(?:%s) (?:==|is) (?:null|None)\b" % names, r"if (?:not |\(!)(?:%s)\b" % names]
    text = "\n".join(lines)
    if re.search(r"void main\(String|\bfun main\(|__name__ == .__main__", text) and not re.search(
            r"(?:System|sys|os)\._?exit\((?!0?\))|exitProcess\((?!0\))|\bthrow |\braise |\bassert\b|SystemExit|\bhalt\(", text):
        for i, line in enumerate(lines):
            if re.search(r"[\"']\s*(?:FAIL|FAILED)\b", line) and re.search(r"print|\?", line):
                found.append((i, "says FAIL only"))
                break
    for i, line in enumerate(lines):
        code = line.strip()
        if code.startswith(("#", "//", "*", "/*", "import ", "from ")):
            continue
        if re.search(r"\bassume(?:True|False|NotNull|NoException|That)\(|@(?:Ignore|Disabled)\b|skipTest\(|unittest\.skip", re.sub(r"\"[^\"]*\"", "", code)):
            found.append((i, "assume"))
        near = lines[max(0, i - 3):i + 1]
        if re.search(r"\b(?:sys\.exit|process\.exit|exitProcess|System\.exit)\(0?\)", code) and not any("NOT RUN: " in l for l in near):
            if "Probe" not in "".join(lines[:30]):
                found.append((i, "exit 0"))
        if any(re.search(a, code) for a in absent) and (kind != ".py" or code.startswith(("if ", "elif ", "except "))):
            after = [code] + [l.strip() for l in lines[i + 1:i + (2 if kind != ".py" else 4)]]
            leaves = any(re.search(r"(?:^|[\s;{)])(?:return|pass)\b|\bfinish\(\)", l) for l in after)
            if leaves and not re.search(r"NOT RUN: |raise |sys\.exit\([^0)]|return [1-9]|check\(false|check\(.*, false", "\n".join(after)):
                found.append((i, "missing and not told"))
    return found


def read_list(root):
    """{(file, what, why): on GitHub}, and what is wrong with the list."""
    listed, bad = {}, []
    path = os.path.join(root, LIST)
    if not os.path.isfile(path):
        return listed, ["%s is not there" % LIST]
    with open(path, encoding="utf-8") as f:
        for n, line in enumerate(f, 1):
            if not line.strip() or line.startswith("#"):
                continue
            parts = [p.strip() for p in line.split("|")]
            if len(parts) != 4 or not all(parts):
                bad.append("%s:%d: wants  file | what | why | on GitHub" % (LIST, n))
            else:
                listed[tuple(parts[:3])] = parts[3]
    return listed, bad


def files(root):
    out = set()
    for pattern in WHERE:
        for p in glob.glob(os.path.join(root, pattern), recursive=True):
            rel = os.path.relpath(p, root).replace(os.sep, "/")
            if rel.endswith(KINDS) and not re.search(r"/(?:out-|shim/|stubs)", rel) and rel not in ABOUT_SKIPS and os.path.isfile(p):
                out.add(rel)
    return sorted(out)


def problems(root, allowed):
    listed, out = read_list(root)
    notes, used, spared = [], set(), set()
    names = files(root)
    for rel in names:
        with open(os.path.join(root, rel), encoding="utf-8", errors="replace") as f:
            lines = f.read().splitlines()
        kind = os.path.splitext(rel)[1]
        found = shell(lines) + unheard(lines) if kind == ".sh" else program(lines, kind)
        for i, line in enumerate(lines):
            if line.strip().startswith(("#", "//", "*")):
                continue
            said = AGREED.findall(line)
            for what, why in said:
                key = (rel, what.strip(), why.strip())
                used.add(key)
                if key not in listed:
                    out.append("%s:%d: \"%s: %s\" is not on the list %s" % (rel, i + 1, what, why, LIST))
                if kind == ".sh" and re.search(r"\bexit (?!77\b|0\b)", line[line.index("NOT RUN: "):]):
                    out.append("%s:%d: after NOT RUN the runner exits 77 (nothing was run) or 0 (the rest was)" % (rel, i + 1))
            if not said and WORDING.search(line):
                found.append((i, "wording"))
        for i, shape in sorted(set(found)):
            if shape == "assume" and any(k[0] == rel and k[1] != "" for k in listed):
                used |= {k for k in listed if k[0] == rel}      # a framework's skip cannot print our line: the list alone names it
                continue
            if (rel, shape) in allowed:
                spared.add((rel, shape))
                continue
            out.append("%s:%d: %s: %s" % (rel, i + 1, shape, lines[i].strip()[:110]))
    for key, why in sorted(allowed.items()):
        if not why.strip():
            out.append("ALLOWED: %s, %s has no reason" % key)
        if key not in spared:
            notes.append("ALLOWED: %s, %s is not there any more; take it off" % key)
    for key in sorted(set(listed) - used):
        out.append("%s: \"%s: %s\" is not in %s; take it off" % (LIST, key[1], key[2], key[0]))
    return out, notes, len(names), len(listed)


def main():
    bad, notes, seen, listed = problems(ROOT, ALLOWED)
    for line in notes + bad:
        print(line)
    if bad:
        print("silent skips: %d to mend. A skip prints  NOT RUN: <what>: <why>  and is named in %s; an answer lost is passed on." % (len(bad), LIST))
        return 1
    print("silent skips: ok, %d files read, %d places that may leave work out, all told and listed%s"
          % (seen, listed, "; %d to take off" % len(notes) if notes else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
