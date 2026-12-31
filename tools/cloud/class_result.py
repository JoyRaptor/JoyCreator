#!/usr/bin/env python3
"""What one class of phone tests did, read from the output of `am instrument -w -r`, and what a whole run came to.

A class is PASS (every method ran), PARTLY RUN (some ran and passed, the others left themselves out), FAIL, or NOT RUN (no method ran).
Until 12-30 one assumption made the whole class a SKIP, though its other methods had run.

    class_result.py one <output file> <class> [device state]   its line for classes.txt, then one line for each method left out or failed
    class_result.py each <output file> <class,class#method,...> [device state]   the same for a run of several classes in one go
    class_result.py total <classes.txt>                         "pass" or "fail", then the count in words, then the kind of machine when
                                                                logcat-live.txt lies beside it (so it stands in the run's summary)
                                                                With list.txt beside it (emu_part.sh writes it) the count is of the list:
                                                                "N classes: P passed, F failed, K known, R never ran", and it adds up to N
    class_result.py source <test folder>                        every test class in it, whole names, found on its own (not by shard_classes.py)
    class_result.py sweep <folder>                              the count for the parts of a full run, a folder each, against what source
                                                                found (whole.txt in each): a class left out of every part's list is missed too
    class_result.py froze <logcat-live.txt> <first line> <class> <output file>   a line for each time a screen of the app did not answer
    class_result.py machine <logcat-live.txt> [classes.txt]     only the kind of machine: "slow machine: N map pfn warnings"
    one and each take a list of known faults at their end:      --known tools/cloud/known-red.txt (how it reads: in that file)

A class that the run never came to (its emulator died twice, or its time was up) is NEVER RAN: emu_part.sh writes that line.
A run fails when a class failed, never ran or is not told of, and when no class ran at all: a run that proved nothing may not read as green. A class that did
not run beside others that did is counted by itself, as in tools/jvm-harness/run-studio-all.sh.
Used by .github/workflows/avatar-emulator.yml and stu7-motion-emulator.yml. Test: tools/cloud/test_class_result.py
"""
import os
import re
import sys

STATUS = "INSTRUMENTATION_STATUS: "

# The cloud hands out two kinds of machine; on the slow one a test takes about 25 times as long, and the emulator's log fills with
# "map pfn ... got write-back". A few of these are normal wherever sound or film is played: of 246 runs of 12-25 to 12-31, 163 had none,
# 80 had 22 to 14,493 (the same classes took about as long as with none), 3 had 126,017 to 267,605 and all ran out of time. class-lines.ps1 has the same number.
SLOW_FROM = 50000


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


def failing(stack):
    """What a method said failed: the lines of its log that begin with FAIL, else the message itself."""
    head = re.split(r"\n\s+at |\nCaused by: ", stack, maxsplit=1)[0]
    lines = [" ".join(line.split()) for line in head.split("\n") if re.match(r"\s*FAIL\b", line)]
    return lines or [first_words(stack)]


def known_faults(text):
    """{class#method: (words, reason)} of tools/cloud/known-red.txt. A line that cannot be read stops everything: it must not be passed over."""
    listed = {}
    for line in text.splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        parts = [p.strip() for p in line.split("|")]
        words = [" ".join(w.split()) for w in parts[1].split(" ;; ")] if len(parts) == 4 else []
        if len(parts) != 4 or not all(parts) or not all(words) or not re.fullmatch(r"[\w.]+#\w+", parts[0]) or parts[0] in listed:
            raise ValueError("known faults: this line cannot be read, or stands there twice: " + line)
        listed[parts[0]] = (words, parts[2])
    return listed


def place(name, method):
    """class#method, as the list has it. A run may have been asked for one method: its name is class#method already."""
    return "%s#%s" % (name.split("#")[0], method)


def is_known(listed, name, m, text):
    """The listed fault and no other: each line that failed holds listed words. A method that never ended left its words outside itself."""
    words = listed.get(place(name, m[0]), ([],))[0]
    said = failing(m[2]) if m[1] is not None else [" ".join(text.split())]
    return bool(words) and all(any(w in line for w in words) for line in said)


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


def one(text, name, device="device", did=None, planned=None, listed=None):
    """The lines of one class; did: its methods, when the output holds other classes too; listed: the known faults."""
    listed = listed or {}
    if did is None:
        did, planned = methods(text)
    ran = [m for m in did if m[1] == 0]
    out = [m for m in did if m[1] in (-3, -4)]
    broke = [m for m in did if m[1] is not None and m[1] not in (0, -3, -4)]
    cut = [m for m in did if m[1] is None]         # it began and never ended
    left = left_out(out)
    failed = ["     failed: %s: %s" % (m[0], ("; ".join(failing(m[2])) or "no message")[:200]) for m in broke]
    counts = "%s run, %d left out" % (plural(len(ran) + len(broke), "method"), len(out))

    mended = [m[0] for m in ran if place(name, m[0]) in listed]
    if mended:
        return (["FAIL %s (mended: turn this check round; %s)" % (name, counts)]
                + ["     mended: %s: it passes now, so its line must go from the list of known faults" % m for m in mended] + failed + left)
    # Known faults only, on an emulator that still lives, and no method that was never reached.
    if (broke or cut) and device == "device" and (planned is None or len(did) >= planned) and all(is_known(listed, name, m, text) for m in broke + cut):
        return ["KNOWN FAULT, still there: %s: %s" % (place(name, m[0]), listed[place(name, m[0])][1]) for m in broke + cut] + left

    well = re.search(r"^OK \(", text, re.M) and not re.search(r"^FAILURES!!!", text, re.M)
    if broke or cut or not well:
        why = []
        if broke:
            why.append("%d failed" % len(broke))
        if cut:
            timed = re.search(r"^(?:retry )?instrument exit: 124\b|^INSTRUMENT ENDED early \(exit 124\)", text, re.M)
            part = timed and re.search(r"^the part's time was up$", text, re.M)
            why.append("%s in %s" % ("the part's time was up" if part else "out of time" if timed else "it broke off", cut[-1][0]))
        if not broke and not cut:
            why.append("a failure outside its methods" if "FAILURES!!!" in text else "it did not come to its end")
        if device != "device" and not broke:
            why.append("the emulator died: run it again")
        return ["FAIL %s (%s; %s)" % (name, ", ".join(why), counts)] + failed + left
    if planned is not None and len(did) < planned:
        return ["FAIL %s (only %d of its %d methods were heard of; %s)" % (name, len(did), planned, counts)] + left
    return quiet(name, ran, out)


def each(text, asked, device="device", listed=None):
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
        mended = any("%s#%s" % (name, m[0]) in (listed or {}) for m in ran)
        # (a break ends the whole run: whoever was not reached then is told of below, so it is no known fault here)
        lines += one(text, name, device, own, planned - len(did) + len(own) if planned is not None else None, listed) if bad or mended else quiet(name, ran, out)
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
    known = len(re.findall(r"^KNOWN FAULT, still there: ", text, re.M))
    if known:
        words.insert(1, plural(known, "known fault"))
    if n["FAIL"] or not ran:
        return "fail: %s%s" % (", ".join(words), "" if n["FAIL"] else ". Nothing ran, so nothing was proved")
    return "pass: " + ", ".join(words)


def count(text, names, whole=None):
    """The same against the list the run was given: every class of it is counted once, by its line in classes.txt.
    whole: the classes of the test folder; then the list must hold just those."""
    names = list(dict.fromkeys(names))
    stray = [c for c in names if c not in whole] if whole is not None else []
    names += [c for c in dict.fromkeys(whole or []) if c not in names]
    kind = {}
    for k, name in re.findall(r"^(PASS|PARTLY RUN|FAIL|NOT RUN|NEVER RAN|KNOWN FAULT, still there:) ([\w.$#]+)", text, re.M):
        if k.startswith("KNOWN") and name not in names:            # its line names the method, the list only the class
            name = name.split("#")[0]
        kind.setdefault(name, k.split(",")[0])
    n = {k: sum(kind.get(c) == k for c in names) for k in ("PASS", "FAIL", "KNOWN FAULT", "NEVER RAN", "PARTLY RUN", "NOT RUN")}
    words = "%d classes: %d passed, %d failed, %d known, %d never ran" % (len(names), n["PASS"], n["FAIL"], n["KNOWN FAULT"], n["NEVER RAN"])
    words += ", %d partly run" % n["PARTLY RUN"] if n["PARTLY RUN"] else ""
    words += ", %d left themselves out" % n["NOT RUN"] if n["NOT RUN"] else ""
    frozen = len(re.findall(r"^FROZE ", text, re.M))
    words += "; %s" % plural(frozen, "freeze") if frozen else ""
    silent = [c for c in names if c not in kind]
    for what, which in (("nothing is told of", silent), ("not in the test folder:", stray)):
        if which:
            words += ". IT DOES NOT ADD UP, %s %d: %s" % (what, len(which), ", ".join(c.split(".")[-1] for c in which))
    red = n["FAIL"] or n["NEVER RAN"] or silent or stray
    ran = n["PASS"] + n["PARTLY RUN"]
    if not ran and not red:
        words += ". Nothing ran, so nothing was proved"
    return ("fail: " if red or not ran else "pass: ") + words


def read(path):
    if not os.path.isfile(path):
        return ""
    with open(path, encoding="utf-8", errors="replace") as f:
        return f.read()


def source(folder):
    """Every class with tests under the folder, by its files alone. The Store ones make the shop's pictures and are no tests."""
    out = []
    for where, _, files in os.walk(folder):
        for f in files:
            name, kind = os.path.splitext(f)
            text = read(os.path.join(where, f)) if kind in (".java", ".kt") and not name.startswith("Store") else ""
            if re.search(r"^\s*@(?:org\.junit\.)?Test\b", text, re.M) and not re.search(r"\babstract\s+class\s+%s\b" % re.escape(name), text):
                package = re.search(r"^\s*package\s+([\w.]+)", text, re.M)
                out.append((package.group(1) + "." if package else "") + name)
    return sorted(out)


def sweep(folder):
    """The parts of a full run together. Every part carries the whole of the test folder, so what no part has a line for is missed."""
    parts = [os.path.join(folder, d) for d in sorted(os.listdir(folder))]
    names = {f: [c for p in parts for c in read(os.path.join(p, f)).split()] for f in ("list.txt", "whole.txt")}
    if not names["whole.txt"]:
        return "fail: 0 classes: no part told what the test folder holds, so nothing is known"
    return count("\n".join(read(os.path.join(p, "classes.txt")) for p in parts), names["list.txt"], names["whole.txt"])


FROZE = re.compile(r"Input event dispatching timed out sending to com\.fadcam[\w.]*/([\w.$]+?)\.\s+Reason: (\w+) .*?Waited (\d+)ms")


def froze(log, name, out=""):
    """One line for each freeze. Android writes one every 5 seconds, with the time waited so far, for as long as it lasts."""
    seen = []
    for screen, window, ms in FROZE.findall(log):
        if seen and seen[-1][:2] == [screen, window] and int(ms) - seen[-1][2] > 3000:
            seen[-1][2] = int(ms)
        else:
            seen.append([screen, window, int(ms)])
    ended = bool(re.search(r"^INSTRUMENTATION_RESULT: longMsg=.* is not responding", out, re.M))
    return ["FROZE %s: %s did not answer for %d s or more, %s" % (name, screen.split(".")[-1], ms // 1000,
            "and Android ended the test" if ended and i == len(seen) - 1 else "waited out") for i, (screen, _, ms) in enumerate(seen)]


def machine(count, classes=""):
    """The kind of machine in words; it changes no verdict. classes: the text of classes.txt."""
    if count < SLOW_FROM:
        return "fast machine: %s" % plural(count, "map pfn warning")
    late = re.search(r"^NOT RUN |^FAIL .*\bout of time in |^ +failed: .*\btimed out\b", classes, re.M)
    return "slow machine: %s%s" % (plural(count, "map pfn warning"), "; repeat once before reading code" if late else "")


def machine_of(log, classes=""):
    """The same from the emulator's log, or "" when there is none (or an empty one): then nothing is known."""
    if not os.path.isfile(log) or not os.path.getsize(log):
        return ""
    with open(log, "rb") as f:
        return machine(sum(b"map pfn" in line for line in f), classes)


def main(args):
    listed = None
    if len(args) > 2 and args[0] in ("one", "each") and args[-2] == "--known":
        with open(args[-1], encoding="utf-8") as f:
            listed = known_faults(f.read())
        args = args[:-2]
    if len(args) in (3, 4) and args[0] in ("one", "each"):
        with open(args[1], encoding="utf-8", errors="replace") as f:
            print("\n".join((one if args[0] == "one" else each)(f.read(), *args[2:], listed=listed)))
    elif len(args) == 2 and args[0] == "total":
        with open(args[1], encoding="utf-8", errors="replace") as f:
            text = f.read()
        kind = machine_of(os.path.join(os.path.dirname(args[1]), "logcat-live.txt"), text)
        names = read(os.path.join(os.path.dirname(args[1]), "list.txt")).split()
        print((count(text, names) if names else total(text)) + ("; " + kind if kind else ""))
    elif len(args) == 2 and args[0] == "source":
        print("\n".join(source(args[1])))
    elif len(args) == 2 and args[0] == "sweep":
        print(sweep(args[1]))
    elif len(args) == 5 and args[0] == "froze":
        for line in froze("\n".join(read(args[1]).split("\n")[int(args[2]) - 1:]), args[3], read(args[4])):
            print(line)
    elif len(args) in (2, 3) and args[0] == "machine":
        text = ""
        if len(args) == 3:
            with open(args[2], encoding="utf-8", errors="replace") as f:
                text = f.read()
        print(machine_of(args[1], text) or "machine not known: no log")
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main(sys.argv[1:]))
