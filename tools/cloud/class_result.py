#!/usr/bin/env python3
"""What one class of phone tests did, read from the output of `am instrument -w -r`, and what a whole run came to.

A class is PASS (every method ran), PARTLY RUN (some ran and passed, the others left themselves out), FAIL, or NOT RUN (no method ran).
Until 12-30 one assumption made the whole class a SKIP, though its other methods had run.

    class_result.py one <output file> <class> [device state]   its line for classes.txt, then one line for each method left out or failed
    class_result.py each <output file> <class,class#method,...> [device state]   the same for a run of several classes in one go
    class_result.py total <classes.txt>                         "pass" or "fail", then the count in words

A run fails when a class failed, and when no class ran at all: a run that proved nothing may not read as green. A class that did
not run beside others that did is counted by itself, as in tools/jvm-harness/run-studio-all.sh.
Used by .github/workflows/avatar-emulator.yml and stu7-motion-emulator.yml. Test: tools/cloud/test_class_result.py
"""
import re
import sys

STATUS = "INSTRUMENTATION_STATUS: "


def methods(text, by_class=False):
    """[(method, end code or None, stack)] in the order they began, one for each method; numtests or None. by_class: the class first."""
    seen, order, now, key, planned = {}, [], {}, None, None
    for line in text.replace("\r", "").split("\n"):
        if line.startswith(STATUS):
            key, _, value = line[len(STATUS):].partition("=")
            now[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code = int(line.split(": ", 1)[1])
            if "test" not in now or "current" not in now:      # a note that a test sent by itself (sendStatus), no method's end
                now, key = {}, None
                continue
            name = "(outside its methods)" if now["test"] == "null" else now["test"]
            if now.get("numtests", "").isdigit():
                planned = int(now["numtests"])
            place = (now.get("class"), name, now.get("current"))
            if place not in seen:
                order.append(place)
                seen[place] = (None, "")
            if code != 1:
                seen[place] = (code, now.get("stack", ""))
            now, key = {}, None
        elif line.startswith("INSTRUMENTATION_"):
            key = None
        elif key is not None:                      # a value may run over several lines (a stack, a message)
            now[key] += "\n" + line
    return [((cls,) if by_class else ()) + (name, *seen[(cls, name, n)]) for cls, name, n in order], planned


def first_words(stack):
    """The message of a stack: what stands after the exception's name, up to the first frame, on one line."""
    words = " ".join(re.split(r"\n\s+at |\nCaused by: ", stack, maxsplit=1)[0].split())
    return re.sub(r"^[\w.$]+(?:Exception|Error|Failure)(?::\s*|$)", "", words)


def reason(code, stack):
    if code == -3:
        return "marked @Ignore"
    said = re.sub(r"^SKIPPED:\s*", "", first_words(stack))
    if not said or re.match(r"got: ", said):       # an assumption without a message says only: got: <false>, expected: is <true>
        return "it gives no reason"
    return said


def plural(n, word):
    return "%d %s%s" % (n, word, "" if n == 1 else "s")


def left_out(out):
    return ["     left out: %s: %s" % (m[0], reason(m[1], m[2])) for m in out]


def quiet(name, ran, out):
    """The lines of a class in which nothing failed."""
    counts = "%s run, %d left out" % (plural(len(ran), "method"), len(out))
    if not ran:
        whys = sorted({reason(m[1], m[2]) for m in out}) or ["it told of no method at all"]
        if len(whys) == 1:
            return ["NOT RUN %s (%s): %s" % (name, counts, whys[0])]
        return ["NOT RUN %s (%s)" % (name, counts)] + left_out(out)
    if out:
        return ["PARTLY RUN %s (%s)" % (name, counts)] + left_out(out)
    return ["PASS %s (%s)" % (name, plural(len(ran), "method"))]


def one(text, name, device="device", did=None, planned=None):
    """The lines of one class; did: its methods, when the output holds other classes too."""
    if did is None:
        did, planned = methods(text)
    ran = [m for m in did if m[1] == 0]
    out = [m for m in did if m[1] in (-3, -4)]
    broke = [m for m in did if m[1] is not None and m[1] not in (0, -3, -4)]
    cut = [m for m in did if m[1] is None]         # it began and never ended
    left = left_out(out)
    failed = ["     failed: %s: %s" % (m[0], (first_words(m[2]) or "no message")[:200]) for m in broke]
    counts = "%s run, %d left out" % (plural(len(ran) + len(broke), "method"), len(out))

    well = re.search(r"^OK \(", text, re.M) and not re.search(r"^FAILURES!!!", text, re.M)
    if broke or cut or not well:
        why = []
        if broke:
            why.append("%d failed" % len(broke))
        if cut:
            timed = re.search(r"^(?:retry )?instrument exit: 124\b|^INSTRUMENT ENDED early \(exit 124\)", text, re.M)
            why.append("%s in %s" % ("out of time" if timed else "it broke off", cut[-1][0]))
        if not broke and not cut:
            why.append("a failure outside its methods" if "FAILURES!!!" in text else "it did not come to its end")
        if device != "device" and not broke:
            why.append("the emulator died: run it again")
        return ["FAIL %s (%s; %s)" % (name, ", ".join(why), counts)] + failed + left
    if planned is not None and len(did) < planned:
        return ["FAIL %s (only %d of its %d methods were heard of; %s)" % (name, len(did), planned, counts)] + left
    return quiet(name, ran, out)


def each(text, asked, device="device"):
    """The lines of every class of one run: `am instrument -e class a.One,a.Two#method`. The classes asked for come first, in their
    order; one that was never heard of is NOT RUN. What belongs to no class (the run's own end) is a FAIL of the run."""
    did, planned = methods(text, by_class=True)
    names = list(dict.fromkeys([a.split("#")[0].strip() for a in asked.split(",") if a.strip()] + [cls or "(no class)" for cls, _, _, _ in did]))
    lines, told = [], False
    for name in names:
        own = [m[1:] for m in did if (m[0] or "(no class)") == name]
        ran = [m for m in own if m[1] == 0]
        out = [m for m in own if m[1] in (-3, -4)]
        bad = [m for m in own if m[1] is None or m[1] not in (0, -3, -4)]
        if bad:
            told = True
        lines += one(text, name, device, own) if bad else quiet(name, ran, out)
    if not told:
        end = one(text, "the run", device, [m[1:] for m in did], planned)[0]
        if end.startswith("FAIL "):
            lines.append(end)
    return lines


def total(text):
    n = {k: len(re.findall(r"^%s " % k, text, re.M)) for k in ("PASS", "PARTLY RUN", "FAIL", "NOT RUN")}
    ran = n["PASS"] + n["PARTLY RUN"]
    words = ["%d passed" % n["PASS"]]
    for k, w in (("PARTLY RUN", "partly run"), ("FAIL", "failed"), ("NOT RUN", "not run")):
        if n[k]:
            words.append("%d %s" % (n[k], w))
    if n["FAIL"] or not ran:
        return "fail: %s%s" % (", ".join(words), "" if n["FAIL"] else ". Nothing ran, so nothing was proved")
    return "pass: " + ", ".join(words)


def main(args):
    if len(args) in (3, 4) and args[0] in ("one", "each"):
        with open(args[1], encoding="utf-8", errors="replace") as f:
            print("\n".join((one if args[0] == "one" else each)(f.read(), *args[2:])))
    elif len(args) == 2 and args[0] == "total":
        with open(args[1], encoding="utf-8", errors="replace") as f:
            print(total(f.read()))
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main(sys.argv[1:]))
