#!/usr/bin/env python3
"""check_no_silent_skips on small made-up scripts: every way of leaving work out without a word is named, the agreed one is not.
Exit 0 = all pass."""
import os
import shutil
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_no_silent_skips as c  # noqa: E402

J = "tools/jvm-harness/"
bad = 0


def check(what, name, text, want, listed="", allowed=None, notes=0):
    """want: a piece of each line the check must print, in order."""
    global bad
    root = tempfile.mkdtemp()
    try:
        for path, body in ((name, text), (c.LIST, "# a comment\n" + listed)):
            full = os.path.join(root, path)
            os.makedirs(os.path.dirname(full), exist_ok=True)
            with open(full, "w", encoding="utf-8") as f:
                f.write(body)
        got, said = c.problems(root, allowed or {})[:2]
    finally:
        shutil.rmtree(root)
    ok = len(got) == len(want) and all(w in g for w, g in zip(want, got)) and len(said) == notes
    bad += not ok
    print("%s   %s%s" % ("ok" if ok else "FAIL", what, "" if ok else ": " + repr((got, said))))


A = J + "run-a.sh"
WHOLE = 'command -v ffmpeg >/dev/null || { echo "NOT RUN: the whole suite: no ffmpeg on this machine"; exit 77; }\njava T\n'
ROW = A + " | the whole suite | no ffmpeg on this machine | runs\n"

check("the agreed line, on the list", A, WHOLE, [], ROW)
check("the agreed line, not on the list", A, WHOLE, ["is not on the list"])
check("the list says another reason", A, WHOLE, ["is not on the list", "is not in " + A], ROW.replace("no ffmpeg", "no time"))
check("after it a runner may not fail", A, WHOLE.replace("77", "1"), ["exits 77"], ROW)
check("a line on the list whose place is gone", A, "java T\n", ["take it off"], ROW)
check("a line on the list without a reason", A, "java T\n", ["wants  file"], A + " | the whole suite | | runs\n")
check("the agreed words without a reason", A, 'echo "NOT RUN: no ffmpeg"; exit 77\n', ["wording"])
check("a reason made up while running", A, 'echo "NOT RUN: it: $WHY"; exit 77\n', ["wording"])

check("another wording", A, 'echo "SKIP  parity: no phone"\n', ["wording"])
check("the old card test: a commit that is not in the clone", A,
      'if ! git cat-file -e "$B^{commit}" 2>/dev/null; then echo "the older test needs $B"; exit "$CARD"; fi\n',
      ["missing and not told"])
check("an early exit 0", A, '[ -z "${PHONE:-}" ] && exit 0\njava T\n', ["exit 0"])
check("a run that cannot fail", A, "java T || true\n", ["|| true"])
check("a missing program, on one line", A, 'command -v node >/dev/null && node t.js\n', ["missing and not told"])
check("a missing program, with no else", A, "if command -v node >/dev/null; then\n  node t.js\nfi\n", ["missing and not told"])
check("a missing program, kept in a variable", A, 'PY=$(command -v python3)\nif [ -n "$PY" ]; then "$PY" t.py; fi\n',
      ["missing and not told"])
check("a missing program that fails", A, 'if command -v node >/dev/null; then\n  node t.js\nelse\n  echo "FAIL no node"; exit 1\nfi\n', [])
check("a missing program that is told", A,
      'if command -v node >/dev/null; then\n  node t.js\nelse\n  echo "NOT RUN: the pilot: no node on this machine"\nfi\n', [],
      A + " | the pilot | no node on this machine | runs\n")
check("a missing runner", "tools/cloud/run-tests.sh", "[ -f tools/x.sh ] && harness x y bash tools/x.sh\n", ["missing and not told"])
check("a missing file that only adds a source", A, '[ -f A.java ] && SRC="$SRC A.java"\njavac $SRC\n', [])
check("a compile that did not run is a failure, not a skip", A, '[ -f A.class ] || { echo "the compile did not run"; exit 1; }\n', [])
check("words in a comment", A, "# SKIP, exit 0, || true\njava T\n", [])

LOST = ["answer lost"]
check("the dialog kit: a test in the middle that nobody listens to", A, "java -cp o Routing .\njava -cp o Banner || exit 1\n", LOST)
check("the same, listened to", A, "java -cp o Routing . || exit 1\njava -cp o Banner\n", [])
check("the undo test: tail answers instead of it", A, "java -cp o Undo | tail -3\n", LOST)
check("the same with pipefail", A, "set -uo pipefail\njava -cp o Undo | tail -3\n", [])
check("the mask group: it says RED and answers well", A,
      'fail=0\nbash x.sh || fail=1\necho "RESULT: $([ $fail -eq 0 ] && echo GREEN || echo RED)"\n', LOST)
check("the same, answering", A, 'fail=0\nbash x.sh || fail=1\necho "RESULT: $fail"\nexit $fail\n', [])
check("a last line that is a test of the count", A, 'bad=0\njava T || bad=1\necho "$bad failed"; [ "$bad" = 0 ]\n', [])
check("the answer kept on the next line", A, "java T\nRC=$?\nexit $RC\n", [])
check("the answer kept after two ifs", A, "if a; then\n  if b; then\n    java T 1\n  else\n    java T 2\n  fi\nelse\n  java T 3\nfi\nRC=$?\nexit $RC\n", [])
check("the last command of a function", A, "run() {\n  java T\n}\nrun; exit $?\n", [])
check("set -e stops at the first failure", A, "set -eu\njava T\njava U\n", [])
check("set -e does not hear through a pipe", A, "set -eu\njava T | tail -1\njava U\n", LOST)

T = J + "ATest.java"
MAIN = 'static void main(String[] a) {\n  System.out.println(ok ? "ok" : "FAIL  it");\n%s}\n'
check("Java: it says FAIL and cannot fail", T, MAIN % "", ["says FAIL only"])
check("Java: it says FAIL and fails", T, MAIN % "  if (bad > 0) System.exit(1);\n", [])
check("Java: another wording", T, 'if (!ffmpeg) System.out.println("NOT CHECKED here: a join (no ffmpeg)");\n', ["wording"])
check("Java: a variable of the machine, without a word", T,
      'String in = System.getenv("REF");\nif (in == null) { finish(); return; }\n', ["missing and not told"])
check("Java: the same, told", T,
      'String in = System.getenv("REF");\nif (in == null) { System.out.println("NOT RUN: the reference: REF is not set"); return; }\n', [],
      T + " | the reference | REF is not set | never\n")
check("Java: a test's own words about skipping", T, 'check(plan.skipped == 1, "skipped when it is not on screen");\n', [])
check("Python: no ffmpeg, without a word", J + "run-a.py", 'if not shutil.which("ffmpeg"):\n    return 0\n', ["missing and not told"])
check("Python: a module that is not there", J + "a.py", "try:\n    import numpy\nexcept ImportError:\n    sys.exit(0)\n", ["exit 0"])
check("Python: a module that is not there, passed over", J + "a.py", "try:\n    import numpy\nexcept ImportError:\n    pass\n",
      ["missing and not told"])
K = "joybrush/core/src/jvmTest/kotlin/ATest.kt"
check("Kotlin: JUnit's own skip", K, "    assumeTrue(file.exists())\n", ["assume"])
check("Kotlin: the same, on the list", K, "    assumeTrue(file.exists())\n", [], K + " | 1 test | the file is not there | never\n")

ALLOW = {(A, "exit 0"): "the end"}
check("allowed, with why", A, "java T || exit 1\nexit 0\n", [], allowed=ALLOW)
check("allowed for one shape is not allowed for another", A, "java T || true\nexit 0\n", ["|| true"], allowed=ALLOW)
check("allowed without why", A, "exit 0\n", ["has no reason"], allowed={(A, "exit 0"): " "})
check("allowed and gone: said, and fails nobody", A, "java T\n", [], allowed=ALLOW, notes=1)
print("silent skips' own test: %d failed" % bad)
sys.exit(1 if bad else 0)
