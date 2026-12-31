#!/usr/bin/env python3
"""class_result.py on outputs in the shape `am instrument -w -r` prints them (taken from real runs of 12-29). Exit 0 = all pass."""
import os
import re
import subprocess
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import class_result as c  # noqa: E402

N = "com.fadcam.ATest"
bad = 0


def output(methods, planned=None, end="OK", tail="instrument exit: 0; device: device\n"):
    """methods: (name, end code or None for one that never ended, stack)."""
    t, planned = "", planned or len(methods)
    for i, (name, code, stack) in enumerate(methods, 1):
        head = "".join("INSTRUMENTATION_STATUS: %s\n" % s for s in ("class=" + N, "current=%d" % i, "id=AndroidJUnitRunner", "numtests=%d" % planned))
        t += head + "INSTRUMENTATION_STATUS: stream=\n%s:\nINSTRUMENTATION_STATUS: test=%s\nINSTRUMENTATION_STATUS_CODE: 1\n" % (N, name)
        if code is not None:
            t += head + ("INSTRUMENTATION_STATUS: stack=%s\n\tat org.junit.Assume.assumeTrue(Assume.java:68)\n\tat %s.%s(ATest.java:9)\n\n" % (stack, N, name) if stack else "")
            t += "INSTRUMENTATION_STATUS: stream=.\nINSTRUMENTATION_STATUS: test=%s\nINSTRUMENTATION_STATUS_CODE: %d\n" % (name, code)
    if end == "OK":
        t += "INSTRUMENTATION_RESULT: stream=\n\nTime: 7.1\n\nOK (%d tests)\n\n\nINSTRUMENTATION_CODE: -1\n" % len(methods)
    elif end == "FAILURES":
        t += "INSTRUMENTATION_RESULT: stream=\n\nTime: 7.1\nThere was 1 failure:\n1) b(%s)\n\nFAILURES!!!\nTests run: 3,  Failures: 1\n\n\nINSTRUMENTATION_CODE: -1\n" % N
    elif end == "crash":
        t += "INSTRUMENTATION_RESULT: shortMsg=Process crashed.\nINSTRUMENTATION_CODE: 0\n"
    return t + tail


def check(what, got, want):
    global bad
    ok = got == want
    bad += not ok
    print("%s   %s%s" % ("ok" if ok else "FAIL", what, "" if ok else ":\n       got  %r\n       want %r" % (got, want)))


def is_class(what, text, *want, **kw):
    check(what, c.one(text, N, **kw), list(want))


A = "org.junit.AssumptionViolatedException: "
F = "java.lang.AssertionError: "
PHONE = ("b", -4, A + "SKIPPED: needs a phone")

is_class("all pass", output([("a", 0, ""), ("b", 0, "")]), "PASS com.fadcam.ATest (2 methods)")
is_class("one assumption: the others ran", output([("a", 0, ""), PHONE, ("c", 0, "")]),
         "PARTLY RUN com.fadcam.ATest (2 methods run, 1 left out)", "     left out: b: needs a phone")
is_class("two reasons, each beside its method", output([("a", 0, ""), PHONE, ("c", -4, A + "SKIPPED: Android 13 and older only")]),
         "PARTLY RUN com.fadcam.ATest (1 method run, 2 left out)", "     left out: b: needs a phone", "     left out: c: Android 13 and older only")
is_class("all assumptions, one reason", output([("a", -4, A + "SKIPPED: emulators only"), ("b", -4, A + "SKIPPED: emulators only")]),
         "NOT RUN com.fadcam.ATest (0 methods run, 2 left out): emulators only")
is_class("all assumptions, different reasons", output([("a", -4, A + "SKIPPED: emulators only"), PHONE]),
         "NOT RUN com.fadcam.ATest (0 methods run, 2 left out)", "     left out: a: emulators only", "     left out: b: needs a phone")
is_class("a failure and an assumption", output([("a", 0, ""), ("b", -2, F + "expected:<1> but was:<2>"), ("c", -4, A + "SKIPPED: needs a phone")], end="FAILURES"),
         "FAIL com.fadcam.ATest (1 failed; 2 methods run, 1 left out)", "     failed: b: expected:<1> but was:<2>", "     left out: c: needs a phone")
is_class("a crash in the middle", output([("a", 0, ""), ("b", None, "")], planned=3, end="crash"),
         "FAIL com.fadcam.ATest (it broke off in b; 1 method run, 0 left out)")
is_class("a crash after an assumption is no skip", output([PHONE, ("c", None, "")], planned=3, end="crash"),
         "FAIL com.fadcam.ATest (it broke off in c; 0 methods run, 1 left out)", "     left out: b: needs a phone")
is_class("out of time", output([("a", 0, ""), ("b", None, "")], end="", tail="instrument exit: 124; device: device\n"),
         "FAIL com.fadcam.ATest (out of time in b; 1 method run, 0 left out)")
is_class("the emulator died", output([("a", None, "")], end="", tail="instrument exit: 1; device: error: no devices\n"),
         "FAIL com.fadcam.ATest (it broke off in a, the emulator died: run it again; 0 methods run, 0 left out)", device="error: no devices")
is_class("a reason with brackets is whole", output([("a", 0, ""), ("b", -4, A + "SKIPPED: needs Android 10 (its toasts) or newer (API 29)")]),
         "PARTLY RUN com.fadcam.ATest (1 method run, 1 left out)", "     left out: b: needs Android 10 (its toasts) or newer (API 29)")
is_class("a reason over two lines", output([("a", 0, ""), ("b", -4, A + "SKIPPED: needs a phone,\nnot this one")]),
         "PARTLY RUN com.fadcam.ATest (1 method run, 1 left out)", "     left out: b: needs a phone, not this one")
is_class("a reason in other words still shows", output([("a", 0, ""), ("b", -4, A + "reverse bakes need an arm64 device")]),
         "PARTLY RUN com.fadcam.ATest (1 method run, 1 left out)", "     left out: b: reverse bakes need an arm64 device")
for said in (A + "got: <false>, expected: is <true>", "org.junit.AssumptionViolatedException"):
    is_class("no reason given: " + said[-12:], output([("a", 0, ""), ("b", -4, said)]),
             "PARTLY RUN com.fadcam.ATest (1 method run, 1 left out)", "     left out: b: it gives no reason")
is_class("@Ignore", output([("a", 0, ""), ("b", -3, "")]), "PARTLY RUN com.fadcam.ATest (1 method run, 1 left out)", "     left out: b: marked @Ignore")
is_class("OK with no method in it", "INSTRUMENTATION_RESULT: stream=\n\nTime: 0\n\nOK (0 tests)\n\n\nINSTRUMENTATION_CODE: -1\n",
         "NOT RUN com.fadcam.ATest (0 methods run, 0 left out): it told of no method at all")
is_class("fewer methods than it promised", output([("a", 0, "")], planned=2), "FAIL com.fadcam.ATest (only 1 of its 2 methods were heard of; 1 method run, 0 left out)")
is_class("a failure outside the methods", output([("a", 0, "")], end="FAILURES"), "FAIL com.fadcam.ATest (a failure outside its methods; 1 method run, 0 left out)")
is_class("no output at all", "", "FAIL com.fadcam.ATest (it did not come to its end; 0 methods run, 0 left out)")
is_class("Windows line ends", output([("a", 0, ""), PHONE]).replace("\n", "\r\n"),
         "PARTLY RUN com.fadcam.ATest (1 method run, 1 left out)", "     left out: b: needs a phone")

NOTE = "INSTRUMENTATION_STATUS: pictures=12\nINSTRUMENTATION_STATUS_CODE: 0\n"
is_class("a test's own note is no method", NOTE + output([PHONE]), "NOT RUN com.fadcam.ATest (0 methods run, 1 left out): needs a phone")
# A listener failed after the first method (the shape of its lines is from a run of 12-29): a FAIL even if the run ends with OK.
is_class("a failure under an OK", output([("a", 0, ""), ("null", -2, F + "filmed with the wrong recorder")]),
         "FAIL com.fadcam.ATest (1 failed; 2 methods run, 0 left out)", "     failed: (outside its methods): filmed with the wrong recorder")

# Several classes in one run (stu7-motion-emulator.yml)
def run_of(what, text, asked, *want, **kw):
    check(what, c.each(text, asked, **kw), list(want))


def several(*classes, **kw):
    """classes: (name, methods). One output, its methods counted through."""
    plain = output([m for _, ms in classes for m in ms], **kw)
    blocks, names = plain.split("INSTRUMENTATION_STATUS: class=" + N), [n for n, ms in classes for m in ms for _ in range(2 if m[1] is not None else 1)]
    return blocks[0] + "".join("INSTRUMENTATION_STATUS: class=" + n + b.replace(N, n) for n, b in zip(names, blocks[1:]))


ONE, TWO = ("a.One", [("a", 0, ""), PHONE]), ("a.Two", [("c", 0, "")])
run_of("each: two classes, one partly run", several(ONE, TWO), "a.One,a.Two#c",
       "PARTLY RUN a.One (1 method run, 1 left out)", "     left out: b: needs a phone", "PASS a.Two (1 method)")
run_of("each: one class left out whole beside one that ran", several(("a.One", [PHONE]), TWO), "a.One,a.Two",
       "NOT RUN a.One (0 methods run, 1 left out): needs a phone", "PASS a.Two (1 method)")
run_of("each: a failure is its own class's", several(("a.One", [("a", -2, F + "no")]), TWO, end="FAILURES"), "a.One,a.Two",
       "FAIL a.One (1 failed; 1 method run, 0 left out)", "     failed: a: no", "PASS a.Two (1 method)")
run_of("each: a crash, and the class after it", several(("a.One", [("a", 0, ""), ("b", None, "")]), end="crash", planned=3), "a.One,a.Two",
       "FAIL a.One (it broke off in b; 1 method run, 0 left out)", "NOT RUN a.Two (0 methods run, 0 left out): it told of no method at all")
run_of("each: broken off between two classes", several(TWO, end="crash", planned=2), "a.Two,a.One",
       "PASS a.Two (1 method)", "NOT RUN a.One (0 methods run, 0 left out): it told of no method at all",
       "FAIL the run (it did not come to its end; 1 method run, 0 left out)")
run_of("each: fewer methods than promised", several(TWO, planned=2), "a.Two", "PASS a.Two (1 method)",
       "FAIL the run (only 1 of its 2 methods were heard of; 1 method run, 0 left out)")
run_of("each: out of time, in stu7's words", several(("a.One", [("a", None, "")]), end="", tail="INSTRUMENT ENDED early (exit 124): the emulator may have died\n"),
       "a.One", "FAIL a.One (out of time in a; 0 methods run, 0 left out)")
run_of("each: no output", "", "a.One", "NOT RUN a.One (0 methods run, 0 left out): it told of no method at all",
       "FAIL the run (it did not come to its end; 0 methods run, 0 left out)")

# A class that stands twice in one run's list (first told to do it wrong, then rightly) never comes out as the better of the two.
WRONG, RIGHT = ("a.One", [("a", -2, F + "the wrong recorder")]), ("a.One", [("a", 0, "")])
twice = [line for _, ms in (WRONG, RIGHT) for line in c.one(output(ms, end="FAILURES" if ms[0][1] else "OK"), "a.One")]
check("twice, each time by itself: two lines, first and second", twice,
      ["FAIL a.One (1 failed; 1 method run, 0 left out)", "     failed: a: the wrong recorder", "PASS a.One (1 method)"])
check("twice, by itself: the run is no pass", c.total("\n".join(twice)), "fail: 1 passed, 1 failed")
for what, order in (("wrong first", (WRONG, RIGHT)), ("wrong last", (RIGHT, WRONG))):
    run_of("twice in one go, %s: the worse of the two" % what, several(*order, end="FAILURES"), "a.One,a.One",
           "FAIL a.One (1 failed; 2 methods run, 0 left out)", "     failed: a: the wrong recorder")
run_of("twice in one go, left out the second time", several(RIGHT, ("a.One", [("a", -4, A + "SKIPPED: x")])), "a.One,a.One",
       "PARTLY RUN a.One (1 method run, 1 left out)", "     left out: a: x")

# Known faults (tools/cloud/known-red.txt)
def refused(line):
    try:
        c.known_faults(line)
        return False
    except ValueError:
        return True


LIST = c.known_faults("# a note\n\n%s#b | FAIL  2: Studio opens ;; timed out (e2 | too slow | a phone\n" % N)
check("the list: its words and its reason", LIST, {N + "#b": (["FAIL 2: Studio opens", "timed out (e2"], "too slow")})
for line in ("a.B#c | words | reason", "a.B | words | reason | mend", "a.B#c |  | reason | mend", "a.B#c | w ;;  ;; x | r | m", "a.B#c | w | r | m\na.B#c | v | r | m"):
    check("the list: a line that cannot be read stops it: " + line[:24], refused(line), True)
LOG = "folder chosen\nPASS  1: fine\nFAIL  2: Studio opens with it"
STILL = "KNOWN FAULT, still there: com.fadcam.ATest#b: too slow"
is_class("known: with its words", output([("a", 0, ""), ("b", -2, F + LOG), ("c", -4, A + "SKIPPED: needs a phone")], end="FAILURES"),
         STILL, "     left out: c: needs a phone", listed=LIST)
check("known: a run asked for that one method", c.one(output([("b", -2, F + LOG)], end="FAILURES"), N + "#b", listed=LIST), [STILL])
check("known: that one method passes now", c.one(output([("b", 0, "")]), N + "#b", listed=LIST)[0],
      "FAIL com.fadcam.ATest#b (mended: turn this check round; 1 method run, 0 left out)")
is_class("known: without the list all is as it was, and the line that failed is shown", output([("b", -2, F + LOG)], end="FAILURES"),
         "FAIL com.fadcam.ATest (1 failed; 1 method run, 0 left out)", "     failed: b: FAIL 2: Studio opens with it")
is_class("known: other words", output([("b", -2, F + "FAIL  3: no sound")], end="FAILURES"),
         "FAIL com.fadcam.ATest (1 failed; 1 method run, 0 left out)", "     failed: b: FAIL 3: no sound", listed=LIST)
is_class("known: its words and another failure beside them", output([("b", -2, F + LOG + "\nFAIL  3: no sound")], end="FAILURES"),
         "FAIL com.fadcam.ATest (1 failed; 1 method run, 0 left out)", "     failed: b: FAIL 2: Studio opens with it; FAIL 3: no sound", listed=LIST)
is_class("known: another method fails too", output([("a", -2, F + "no"), ("b", -2, F + LOG)], end="FAILURES"),
         "FAIL com.fadcam.ATest (2 failed; 2 methods run, 0 left out)", "     failed: a: no", "     failed: b: FAIL 2: Studio opens with it", listed=LIST)
is_class("known: it passes now", output([("a", 0, ""), ("b", 0, "")]), "FAIL com.fadcam.ATest (mended: turn this check round; 2 methods run, 0 left out)",
         "     mended: b: it passes now, so its line must go from the list of known faults", listed=LIST)
is_class("known: left out is left out", output([("a", 0, ""), PHONE]), "PARTLY RUN com.fadcam.ATest (1 method run, 1 left out)",
         "     left out: b: needs a phone", listed=LIST)
SLOW = "INSTRUMENTATION_RESULT: longMsg=Input dispatching timed out (e2e7769 a/b is not responding)\nINSTRUMENTATION_CODE: 0\n"
is_class("known: a time-out ends the process, its words stand at the end", output([("a", 0, ""), ("b", None, "")], end="") + SLOW, STILL, listed=LIST)
is_class("known: a time-out with a method not reached", output([("b", None, "")], planned=2, end="") + SLOW,
         "FAIL com.fadcam.ATest (it broke off in b; 0 methods run, 0 left out)", listed=LIST)
is_class("known: never when the emulator died", output([("b", None, "")], end="") + SLOW,
         "FAIL com.fadcam.ATest (it broke off in b, the emulator died: run it again; 0 methods run, 0 left out)", listed=LIST, device="error: device offline")
ONES = c.known_faults("a.One#a | no | too slow | a phone")
run_of("known, each: beside a class that passes", several(("a.One", [("a", -2, F + "no")]), TWO, end="FAILURES"), "a.One,a.Two",
       "KNOWN FAULT, still there: a.One#a: too slow", "PASS a.Two (1 method)", listed=ONES)
run_of("known, each: mended", several(("a.One", [("a", 0, "")]), TWO), "a.One,a.Two", "FAIL a.One (mended: turn this check round; 1 method run, 0 left out)",
       "     mended: a: it passes now, so its line must go from the list of known faults", "PASS a.Two (1 method)", listed=ONES)
run_of("known, each: it broke the run off before the next class", several(("a.One", [("a", None, "")]), end="", planned=2) + "INSTRUMENTATION_RESULT: longMsg=no\n",
       "a.One,a.Two", "FAIL a.One (it broke off in a; 0 methods run, 0 left out)", "NOT RUN a.Two (0 methods run, 0 left out): it told of no method at all", listed=ONES)
check("a run: known faults apart", c.total("PASS a (1 method)\n%s\n" % STILL), "pass: 1 passed, 1 known fault")
check("a run: known faults only", c.total(STILL + "\n"), "fail: 0 passed, 1 known fault. Nothing ran, so nothing was proved")

# The list itself: every line can be read, and names a test that is still there.
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
with open(os.path.join(ROOT, "tools", "cloud", "known-red.txt"), encoding="utf-8") as f:
    REAL = c.known_faults(f.read())
for place in REAL:
    cls, method = place.split("#")
    path = os.path.join(ROOT, "app", "src", "androidTest", "java", *cls.split(".")) + ".java"
    source = open(path, encoding="utf-8").read() if os.path.exists(path) else ""
    check("the list: %s is a test" % place, " void %s(" % method in source, True)

check("a run: all passed", c.total("PASS a (1 method)\nPASS b (2 methods)\n"), "pass: 2 passed")
check("a run: the parts are counted apart", c.total("PASS a (1 method)\nPARTLY RUN b (1 method run, 1 left out)\n     left out: x: FAIL y\nNOT RUN c (0): d\n"),
      "pass: 1 passed, 1 partly run, 1 not run")
check("a run: one failed", c.total("PASS a (1 method)\nFAIL b (1 failed)\n"), "fail: 1 passed, 1 failed")
check("a run: nothing ran", c.total("NOT RUN c (0): emulators only\n"), "fail: 0 passed, 1 not run. Nothing ran, so nothing was proved")
check("a run: no class at all", c.total(""), "fail: 0 passed. Nothing ran, so nothing was proved")

# The count against the list: every class of it once, and it adds up or is red
ALL = "PASS a.One (1 method)\nFAIL a.Two (1 failed)\n     failed: b: no\nKNOWN FAULT, still there: a.Three#x: why\nKNOWN FAULT, still there: a.Three#y: why\n" \
      "NEVER RAN a.Four: the emulator died twice\nPARTLY RUN a.Five (1 method run, 1 left out)\nNOT RUN a.Six (0 methods run, 1 left out): x\nNOTE the emulator died before a.Two: x\n"
SIX = ["a.One", "a.Two", "a.Three", "a.Four", "a.Five", "a.Six"]
check("count: every kind once", c.count(ALL, SIX), "fail: 6 classes: 1 passed, 1 failed, 1 known, 1 never ran, 1 partly run, 1 left themselves out")
check("count: all passed", c.count("PASS a.One (1 method)\nPASS a.Two (1 method)\n", SIX[:2]), "pass: 2 classes: 2 passed, 0 failed, 0 known, 0 never ran")
check("count: one never ran is red", c.count("PASS a.One (1 method)\nNEVER RAN a.Two: x\n", SIX[:2]), "fail: 2 classes: 1 passed, 0 failed, 0 known, 1 never ran")
check("count: a class nobody told of is red, by name", c.count("PASS a.One (1 method)\n", SIX[:2]),
      "fail: 2 classes: 1 passed, 0 failed, 0 known, 0 never ran. IT DOES NOT ADD UP, nothing is told of 1: Two")
check("count: single methods are counted as they were asked for", c.count("PASS a.One#x (1 method)\nKNOWN FAULT, still there: a.One#y: why\n", ["a.One#x", "a.One#y"]),
      "pass: 2 classes: 1 passed, 0 failed, 1 known, 0 never ran")
check("count: nothing ran", c.count("NOT RUN a.One (0): x\n", SIX[:1]),
      "fail: 1 classes: 0 passed, 0 failed, 0 known, 0 never ran, 1 left themselves out. Nothing ran, so nothing was proved")

# An older full run counted by hand: dead before its first method, or told of nowhere, is never ran
import sweep_count  # noqa: E402
DEAD = "FAIL a.Two (it did not come to its end, the emulator died: run it again; 0 methods run, 0 left out)"
check("by hand: both kinds of loss are never ran", sweep_count.tell("PASS a.One (1 method)\n%s\nFAIL a.Four (1 failed)\n" % DEAD, ["a.One", "a.Two", "a.Three", "a.Four"]),
      ["fail: 4 classes: 1 passed, 1 failed, 0 known, 2 never ran", "  FAIL a.Four (1 failed)", "  NEVER RAN a.Two: the emulator was dead",
       "  NEVER RAN a.Three: no part has a line for it"])
check("by hand: all well", sweep_count.tell("PASS a.One (1 method)\n", ["a.One"]), ["pass: 1 classes: 1 passed, 0 failed, 0 known, 0 never ran"])

# The freezes in the log: a line every 5 seconds is one freeze, a new one begins at 5 again
LINE = "I/WindowManager(  1): Input event dispatching timed out sending to com.fadcam.beta/cc.x.%s.  Reason: %s com.fadcam.beta/cc.x.%s (server) is not responding. Waited %dms for FocusEvent(hasFocus=false)\n"
LOG = "".join(LINE % (a, w, a, ms) for a, w, ms in (("TextLab", "a1", 5003), ("TextLab", "a1", 10105), ("TextLab", "a1", 5012), ("VisLab", "b2", 5001)))
WAITED = ["FROZE a.One: %s did not answer for %d s or more, waited out" % x for x in (("TextLab", 10), ("TextLab", 5), ("VisLab", 5))]
check("froze: three, with their screens and seconds", c.froze(LOG, "a.One"), WAITED)
check("froze: the last one ended the test", c.froze(LOG, "a.One", "INSTRUMENTATION_RESULT: longMsg=Input dispatching timed out (b2 x (server) is not responding. Waited)\n"),
      WAITED[:2] + ["FROZE a.One: VisLab did not answer for 5 s or more, and Android ended the test"])
check("froze: another app's is not ours", c.froze(LOG.replace("com.fadcam.beta", "com.android.launcher"), "a.One"), [])

# The kind of machine
LATE = "FAIL a.One (out of time in b; 0 methods run, 0 left out)\n"
AGAIN = "slow machine: 267605 map pfn warnings; repeat once before reading code"
check("machine: none", c.machine(0, LATE), "fast machine: 0 map pfn warnings")
check("machine: the most a run at full speed had", c.machine(14493, LATE), "fast machine: 14493 map pfn warnings")
check("machine: the least a slow run had", c.machine(126017, "PASS a.One (1 method)\n"), "slow machine: 126017 map pfn warnings")
check("machine: slow, a check failed", c.machine(126017, "FAIL a.One (1 failed)\n     failed: b: 2 dp off\n"), "slow machine: 126017 map pfn warnings")
check("machine: slow, out of time", c.machine(267605, LATE), AGAIN)
check("machine: slow, not run", c.machine(267605, "PASS a.One (1 method)\nNOT RUN a.Two (0 methods run, 0 left out): x\n"), AGAIN)
check("machine: slow, a wait of its own timed out", c.machine(267605, "FAIL a.One (1 failed)\n     failed: b: timed out after 20 s\n"), AGAIN)


def told(*args):
    return subprocess.run([sys.executable, "-B", c.__file__] + list(args), stdout=subprocess.PIPE).stdout.decode("utf-8").strip()


with tempfile.TemporaryDirectory() as folder:
    classes, log = os.path.join(folder, "classes.txt"), os.path.join(folder, "logcat-live.txt")
    with open(classes, "w", encoding="utf-8") as f:
        f.write(LATE)
    check("total: no log beside it, as before", told("total", classes), "fail: 0 passed, 1 failed")
    open(log, "wb").close()
    check("total: an empty log says nothing of the machine", told("total", classes), "fail: 0 passed, 1 failed")
    with open(log, "wb") as f:
        f.write(b"I/Other: \xff\nW/x86/PAT: map pfn RAM range req write-combining, got write-back\n")
    check("total: one warning is a fast machine", told("total", classes), "fail: 0 passed, 1 failed; fast machine: 1 map pfn warning")
    with open(log, "ab") as f:
        f.write(b"W/x86/PAT: map pfn RAM range\n" * (c.SLOW_FROM - 1))
    slow = "slow machine: %d map pfn warnings; repeat once before reading code" % c.SLOW_FROM
    check("total: slow, and the verdict is the same", told("total", classes), "fail: 0 passed, 1 failed; " + slow)
    check("machine: by itself", told("machine", log, classes), slow)

# A full run: its parts against the test folder itself
with tempfile.TemporaryDirectory() as folder:
    def put(path, text):
        path = os.path.join(folder, path)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            f.write(text)
    for name in ("One", "Two", "Three"):
        put("src/a/%s.java" % name, "package a;\nclass %s {\n    @Test\n    public void x() {}\n}\n" % name)
    put("src/a/deep/Four.kt", "package a.deep\nclass Four {\n    @Test fun x() {}\n}\n")
    put("src/a/StoreOne.java", "package a;\nclass StoreOne {\n    @Test public void x() {}\n}\n")
    put("src/a/Helper.java", "package a;\n/** for a @Test */\nclass Helper {}\n")
    put("src/a/Base.java", "package a;\nabstract class Base {\n    @Test public void x() {}\n}\n")
    found = told("source", os.path.join(folder, "src")).split()
    check("source: the tests, below folders too, no helper, no shop pictures", found, ["a.One", "a.Three", "a.Two", "a.deep.Four"])
    whole, parts = "\n".join(found) + "\n", os.path.join(folder, "parts")
    put("parts/x-shard0/whole.txt", whole)
    put("parts/x-shard0/list.txt", "a.One\na.Two\n")
    put("parts/x-shard0/classes.txt", "PASS a.One (1 method)\nPASS a.Two (1 method)\n")
    check("sweep: a part that brought nothing is missed by its classes", told("sweep", parts),
          "fail: 4 classes: 2 passed, 0 failed, 0 known, 0 never ran. IT DOES NOT ADD UP, nothing is told of 2: Three, Four")
    put("parts/x-shard1/whole.txt", whole)
    put("parts/x-shard1/list.txt", "a.Three\n")
    put("parts/x-shard1/classes.txt", "PASS a.Three (1 method)\n")
    check("sweep: a class of the folder in no part's list is red, though every part was green", told("sweep", parts),
          "fail: 4 classes: 3 passed, 0 failed, 0 known, 0 never ran. IT DOES NOT ADD UP, nothing is told of 1: Four")
    put("parts/x-shard1/list.txt", "a.Three\na.deep.Four\n")
    put("parts/x-shard1/classes.txt", "PASS a.Three (1 method)\nPASS a.deep.Four (1 method)\n")
    check("sweep: all there", told("sweep", parts), "pass: 4 classes: 4 passed, 0 failed, 0 known, 0 never ran")
    put("parts/x-shard1/list.txt", "a.Three\na.deep.Four\na.Gone\n")
    put("parts/x-shard1/classes.txt", "PASS a.Three (1 method)\nPASS a.deep.Four (1 method)\nPASS a.Gone (1 method)\n")
    check("sweep: a class that is not in the folder", told("sweep", parts),
          "fail: 5 classes: 5 passed, 0 failed, 0 known, 0 never ran. IT DOES NOT ADD UP, not in the test folder: 1: Gone")
    os.makedirs(os.path.join(folder, "none"))
    check("sweep: no part at all", told("sweep", os.path.join(folder, "none")), "fail: 0 classes: no part told what the test folder holds, so nothing is known")

with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "class-lines.ps1"), encoding="utf-8") as f:
    check("class-lines.ps1 has the same number", re.findall(r"^\$SlowFrom = (\d+)", f.read(), re.M), [str(c.SLOW_FROM)])

print("class result: %d failed" % bad)
sys.exit(1 if bad else 0)
