#!/usr/bin/env python3
"""check_test_lists on a small made-up tree: what counts as run, and what must be named. Exit 0 = all pass."""
import os
import shutil
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_test_lists as c  # noqa: E402

FILES = {
    ".github/workflows/studio-tests.yml": "on:\n  push:\n    paths:\n      - 'tools/jvm-harness/run-onlypath.sh'\n"
                                          "jobs:\n  studio:\n    with:\n      suites: studio\n",
    ".github/workflows/own.yml": "on:\n  push:\njobs:\n  a:\n    steps:\n      - run: bash tools/jvm-harness/run-own.sh\n",
    ".github/workflows/hand.yml": "on:\n  workflow_dispatch:\njobs:\n  a:\n    steps:\n      - run: bash tools/jvm-harness/run-byhand.sh\n",
    "tools/cloud/run-tests.sh": "for s in $SUITES; do\n    case \"$s\" in\n"
                                "        studio)\n            harness studio x bash tools/jvm-harness/run-studio-all.sh ;;\n"
                                "        joybot)\n            harness b x bash tools/jvm-harness/run-body.sh ;;\n    esac\ndone\n",
    "tools/jvm-harness/run-studio-all.sh": 'STUDIO_SUITES="one two"\nSTUDIO_SUITES="$STUDIO_SUITES wrap" # not run-said.sh\n'
                                           '# STUDIO_SUITES="$STUDIO_SUITES switchedoff"\n',
    "tools/jvm-harness/run-one.sh": 'bash "$here/run-inner.sh"\n# bash tools/jvm-harness/run-said.sh\n',
    "tools/jvm-harness/run-two.sh": "",
    "tools/jvm-harness/run-wrap.sh": 'exec bash "$(dirname "$0")/../deep-tests/run.sh"\n',
    "tools/jvm-harness/run-inner.sh": "",
    "tools/jvm-harness/run-own.sh": "",
    "tools/jvm-harness/run-body.sh": "",
    "tools/deep-tests/run.sh": "",
}
FORGOTTEN = ["tools/jvm-harness/run-byhand.sh", "tools/jvm-harness/run-onlypath.sh", "tools/jvm-harness/run-said.sh",
             "tools/jvm-harness/run-switchedoff.sh", "tools/lost-tests/run.sh"]
JOYBOT = {"suite joybot": "by hand"}
bad = 0


def check(what, files, exceptions, want, said=()):
    global bad
    root = tempfile.mkdtemp()
    try:
        for path, text in files.items():
            full = os.path.join(root, path)
            os.makedirs(os.path.dirname(full), exist_ok=True)
            with open(full, "w", encoding="utf-8") as f:
                f.write(text)
        got, notes = c.problems(root, exceptions)[:2]
    finally:
        shutil.rmtree(root)
    ok = got == want and notes == list(said)
    bad += not ok
    print("%s   %s%s" % ("ok" if ok else "FAIL", what, "" if ok else ": " + repr((got, notes))))


def without(name):
    return {k: v for k, v in FILES.items() if k != name}


check("all that a push reaches is run", FILES, JOYBOT, [])
check("each forgotten one is named", dict(FILES, **{f: "" for f in FORGOTTEN}), JOYBOT,
      ["%s runs in no list" % f for f in FORGOTTEN])
check("a suite started by hand is not run", FILES, {}, ["tools/jvm-harness/run-body.sh runs in no list"])
check("an exception needs a reason", FILES, {"suite joybot": " "}, ["EXCEPTIONS: suite joybot has no reason"])
check("an exception for one that runs is named", FILES, dict(JOYBOT, **{"tools/jvm-harness/run-two.sh": "slow"}),
      ["EXCEPTIONS: tools/jvm-harness/run-two.sh runs by itself now; take it off"])
GONE = "EXCEPTIONS: tools/jvm-harness/run-gone.sh is not there any more; take it off"
check("an exception for one that is gone is said, and fails nobody", FILES,
      dict(JOYBOT, **{"tools/jvm-harness/run-gone.sh": "slow"}), [], [GONE])
check("even then it needs a reason", FILES, dict(JOYBOT, **{"tools/jvm-harness/run-gone.sh": ""}),
      ["EXCEPTIONS: tools/jvm-harness/run-gone.sh has no reason"], [GONE])
check("a listed one that is not there is named", without("tools/jvm-harness/run-two.sh"), JOYBOT,
      ["tools/jvm-harness/run-two.sh is on the Studio list and is not there"])
print("test lists' own test: %d failed" % bad)
sys.exit(1 if bad else 0)
