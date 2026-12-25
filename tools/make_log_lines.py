#!/usr/bin/env python3
"""Makes app/src/main/assets/log/lines.txt: every line the app itself can write in its debug log, as a pattern.

The debug log is a file people send to strangers. cc.joycreator.log.Scrub finds the pattern a message was made from, keeps
its fixed words, and lets through of the parts filled in only what cannot be a person's: numbers, true and false, and the
names below. Run it when log lines have changed: a line that is not in the list yet only loses its words.

    python -B tools/make_log_lines.py
    python -B tools/make_log_lines.py --missing    (changes nothing: how many log calls the list does not know yet)

The file, a line each:  T<tab>tag   the patterns under this tag follow (* any tag, ! what a fault says of itself)
                        P<tab>text  with \\1 for a part filled in, \\2 for a state or a kind, \\3 for a name or an address
                        O           under this tag are also messages with no fixed words at all
                        N<tab>name  a constant or class of the app
"""
import argparse
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parent.parent
SOURCES = [ROOT / "app/src/main/java", ROOT / "studiokit/src/main/java"]
OUT = ROOT / "app/src/main/assets/log/lines.txt"
ANY, KIND, NAME = "\1", "\2", "\3"
MOST = 24        # ways one call can read, with its choices ("a ? b : c")

# what Android and Java say of a fault; {} is filled in
FAULTS = """{}: open failed: {} (No such file or directory)
{}: open failed: {} (Permission denied)
{}: open failed: {} (Read-only file system)
{}: open failed: {} (Operation not permitted)
write failed: {} (No space left on device)
write failed: {} (Broken pipe)
No space left on device
Permission denied
Broken pipe
Software caused connection abort
Connection refused
Connection reset
Socket closed
Stream closed
Unable to resolve host {}: No address associated with hostname
Failed to connect to {}
Attempt to invoke virtual method {} on a null object reference
Attempt to invoke interface method {} on a null object reference
Attempt to read from field {} on a null object reference
Attempt to get length of null array
Index: {}, Size: {}
Index {} out of bounds for length {}
length={}; index={}
Can't create handler inside thread {} that has not called Looper.prepare()
Only the original thread that created a view hierarchy can touch its views.
Can not perform this action after onSaveInstanceState
Fragment {} not attached to a context.
Fragment {} not attached to an activity.
Canvas: trying to use a recycled bitmap {}
Can't compress a recycled bitmap
Session has been closed; further changes are illegal.
CameraDevice was already closed
The camera device has encountered a serious error
The camera device is already in use
Failed to allocate a {} byte allocation with {} free bytes and {} until OOM{}
startRecording() called on an uninitialized AudioRecord.
Not allowed to start service {}
Permission Denial: {}""".split("\n")

# lines the app no longer writes, with the place in them: a log on somebody's phone may still have them (Scrub.PLACED)
OLD = {"RecordingService": ["Using location for SAF recording: {}, {}", "Using location for internal recording: {}, {}",
                            "METADATA_CHECK: Found location data in video: {}"],
       "FragmentedMp4MuxerWrap": ["Location metadata set: {}, {}"]}

LOG = re.compile(r"(?<![\w.])(?:com\.fadcam\.)?(F?Log)\.(?:d|i|w|e|v|wtf)\(")
THROWN = re.compile(r"\bnew\s+\w+(?:Exception|Error)\(")
STRING = re.compile(r'"((?:\\.|[^"\\\n])*)"')
CODE = re.compile(r'"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'|//[^\n]*|/\*.*?\*/', re.S)
NAMED = re.compile(r"(?i)name|title|label|text|path|ur[il]|file|folder|dir\b|query|word|prompt|caption|note|content|body|artist|"
                   r"display|address|ssid|person|said|answer|reply|tree|doc|song|line|token|key|location|mail")
STATE = re.compile(r"(?:\.name\(\)|getSimpleName\(\)|(?:[sS]tate|[mM]ode)(?:\(\))?)$")
COUNT = re.compile(r"(?i)(?:\.length(?:\(\))?|size\(\)|count(?:\(\))?|\.is\w+\(\)|\.has\w+\(\)|\.exists\(\)|\.can\w+\(\)|[=!]=.*|index|ms|us|bytes)$")


def bare(text):
    """Without comments; what stands in quotes stays."""
    return CODE.sub(lambda m: m.group() if m.group()[0] in "\"'" else " ", text)


def cut(text, sign):
    """At every sign that stands outside quotes and brackets."""
    out, depth, quote, start, i = [], 0, None, 0, 0
    while i < len(text):
        c = text[i]
        if quote:
            if c == "\\":
                i += 1
            elif c == quote:
                quote = None
        elif c in "\"'":
            quote = c
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
            if depth < 0:
                return out + [text[start:i].strip()], i
        elif c == sign and depth == 0:
            if sign == "+" and "+" in (text[i + 1:i + 2], text[i - 1:i]):
                i += 1
                continue
            out.append(text[start:i].strip())
            start = i + 1
        i += 1
    return out + [text[start:].strip()], i


def plain(quoted):
    signs = {"n": "\n", "t": "\t", "r": "", "b": "", "f": "", "0": ""}
    s = re.sub(r"\\u+([0-9a-fA-F]{4})|\\(.)", lambda m: chr(int(m.group(1), 16)) if m.group(1) else signs.get(m.group(2), m.group(2)), quoted)
    return re.sub("[\1\2\3\r]", "", s)


def slot(code):
    if STATE.search(code) and not NAMED.search(code.replace(".name()", "")):
        return KIND
    return NAME if NAMED.search(code) and not COUNT.search(code) else ANY


def ways(code, known, depth=0):
    """Every text this piece of Java can give, its parts marked."""
    code = code.strip()
    if depth > 6:
        return [slot(code)]
    pieces, _ = cut(code, "+")
    if len(pieces) > 1:
        all_ = [""]
        for p in pieces:
            some = ways(p, known, depth + 1)
            if len(all_) * len(some) > MOST:
                some = [slot(p)]
            all_ = [a + s for a in all_ for s in some]
        return all_
    m = STRING.fullmatch(code)
    if m:
        return [plain(m.group(1))]
    if re.fullmatch(r"'(?:\\.|[^\\])'", code):
        return [plain(code[1:-1])]
    if code.startswith("(") and cut(code[1:], "\0")[1] == len(code) - 2:
        return ways(code[1:-1], known, depth + 1)
    asked, _ = cut(code, "?")
    if len(asked) == 2 and '"' in code:
        a, b = (lambda x: (x[0], ":".join(x[1:])))(cut(asked[1], ":")[0])
        return list(dict.fromkeys(ways(a, known, depth + 1) + ways(b, known, depth + 1)))
    if len(asked) > 2 and '"' in code:
        rest = code[code.index("?") + 1:]
        parts = cut(rest, ":")[0]
        if "?" not in parts[0]:
            return list(dict.fromkeys(ways(parts[0], known, depth + 1) + ways(":".join(parts[1:]), known, depth + 1)))
    m = re.match(r"String\.format\(", code)
    if m:
        args = cut(code[m.end():], ",")[0]
        args = args if args[0].startswith('"') else args[1:]
        if args:
            forms = ways(args[0], known, depth + 1)
            given = iter(args[1:])
            return [re.sub(r"%(?:\d+\$)?[-+#0 ,(]*\d*(?:\.\d+)?([a-zA-Z%])", lambda s: "%" if s.group(1) == "%" else "\n" if s.group(1) == "n"
                           else (ANY if s.group(1) in "dxXfeg" else slot(next(given, ""))), f) for f in forms]
    if re.fullmatch(r"\w+", code) and code in known:
        made = ways(known[code], {k: v for k, v in known.items() if k != code}, depth + 1)
        return list(dict.fromkeys(made + [slot(code)]))              # it may have been set again since
    return [slot(code)]


def tidy(p):
    p = re.sub("[\1\2\3]{2,}", lambda m: NAME if NAME in m.group() else ANY, p)
    return p.strip(" \n")


def known_lines():
    """The lines the file has now, by tag."""
    out, tag = {}, None
    for l in OUT.read_text(encoding="utf-8").split("\n") if OUT.exists() else []:
        if l.startswith("T\t"):
            tag = l[2:]
        elif tag is not None and l:
            out.setdefault(tag, set()).add(l)
    return out


def kept(p):
    return "O" if p == "O" else "P\t" + p.replace("\\", "\\\\").replace("\n", "\\n")


def main():
    asked = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    asked.add_argument("--missing", action="store_true", help="change nothing, only count the log calls the list does not know yet")
    missing = [] if asked.parse_args().missing else None
    had = known_lines()
    lines, names = {}, set()
    for f in FAULTS:
        lines.setdefault("!", set()).add(f.replace("{}", ANY))
    for tag, old in OLD.items():
        lines.setdefault(tag, set()).update(p.replace("{}", ANY) for p in old)
    calls = wordless = 0
    for root in SOURCES:
        for path in sorted(root.rglob("*.java")):
            text = bare(path.read_text(encoding="utf-8"))
            names.add(path.stem)
            names.update(re.findall(r"\b(?:class|enum|interface)\s+([A-Z]\w+)", text))
            names.update(re.findall(r"\b[A-Z]\w*(?:Exception|Error)\b", text))
            names.update(re.findall(r"\bstatic\s+final\s+[\w<>\[\], .]+?\s([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)\s*=", text))
            for body in re.findall(r"\benum\s+\w+[^{]*\{([^;}]*)", text):
                names.update(re.findall(r"(?:^|[,{)])\s*([A-Z][A-Z0-9_]*)\b", body))
            fixed = dict(re.findall(r"\bString\s+(\w+)\s*=\s*\"([^\"\n]*)\"\s*;", text))
            androids = "import android.util.Log;" in text
            for m in LOG.finditer(text):
                if m.group(1) == "Log" and androids:
                    continue
                args = cut(text[m.end():], ",")[0]
                if len(args) < 2:
                    continue
                q = STRING.fullmatch(args[0])
                tag = q.group(1) if q else fixed.get(args[0], "*")
                known = {}
                for v in set(re.findall(r"\b[a-z]\w*\b", " ".join(args[1:]))):      # String said = "..." + x;  just before
                    made = list(re.finditer(r"\bString\s+" + v + r"\s*=(?!=)\s*", text[max(0, m.start() - 4000):m.start()]))
                    if made:
                        known[v] = cut(text[max(0, m.start() - 4000) + made[-1].end():], ";")[0][0]
                calls += 1
                group = lines.setdefault(tag, set())
                some = set(ways(args[1], known))
                if len(args) > 2:
                    some |= set(ways(" + ".join("(" + a + ")" for a in args[1:]), known))
                some = {tidy(p) for p in some}
                if missing is not None:
                    want = {p for p in some if re.search(r"[^\W\d_]{2}", p)} or {"O"}
                    if any(kept(p) not in had.get(tag, ()) for p in want):
                        missing.append(f"{path.stem}:{text.count(chr(10), 0, m.start()) + 1}")
                if any(re.search(r"[^\W\d_]{2}", re.sub("[\1\2\3]", "", p)) for p in some):
                    group.update(p for p in some if re.search(r"[^\W\d_]{2}", p))
                else:
                    group.add("O")
                    wordless += 1
            for m in THROWN.finditer(text):
                first = cut(text[m.end():], ",")[0][0]
                for p in ways(first, {}) if '"' in first else []:
                    if len(re.findall(r"[^\W\d_]{2,}", re.sub("[\1\2\3]", " ", p))) >= 3:
                        lines["!"].add(tidy(p))
    if missing is not None:
        print(f"{len(missing)} of {calls} log calls are not in {OUT.name} yet (they lose their words in the debug log, nothing leaks)"
              + (": " + ", ".join(missing[:8]) + (" ..." if len(missing) > 8 else "") if missing else ""))
        return
    out = ["N\t" + n for n in sorted(names)]
    for tag in sorted(lines):
        out.append("T\t" + tag)
        out += [kept(p) for p in sorted(lines[tag])]
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(out) + "\n", encoding="utf-8", newline="\n")
    print(f"{calls} calls, {wordless} without fixed words, {sum(map(len, lines.values()))} patterns, {len(names)} names, "
          f"{OUT.stat().st_size} bytes in {OUT.relative_to(ROOT).as_posix()}")


if __name__ == "__main__":
    main()
