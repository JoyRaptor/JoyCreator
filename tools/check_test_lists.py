#!/usr/bin/env python3
"""No test script may be forgotten: each one has to run on GitHub by itself.

The settings tests could not even start for 15 days (12-10 to 12-25) and nobody saw it, because no list named them.
A test script here is tools/jvm-harness/run-*.sh and every tools/<folder>/run*.sh. It counts as run when a workflow that
starts on a push reaches it: named in the workflow itself, in a suite the workflow asks tools/cloud/run-tests.sh for, on
the list of tools/jvm-harness/run-studio-all.sh, or called by a script that is reached. Words in a comment do not count.

A new test: put its name on the list in run-studio-all.sh (its own line merges cleanly). One in a folder of its own gets
a small tools/jvm-harness/run-<name>.sh that starts it. EXCEPTIONS is for measurements and what needs a hand or a phone, each with why.
Usage: python -B tools/check_test_lists.py            (exit 0 = none forgotten)
"""
import glob
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RUN_ALL = "tools/jvm-harness/run-studio-all.sh"
RUN_TESTS = "tools/cloud/run-tests.sh"
# A script's path, or "suite <name>" for all that a suite of run-tests.sh starts -> why it does not run by itself.
EXCEPTIONS = {
    "tools/jvm-harness/run-frame-parity-matrix.sh":
        "a drawing board, not a test of the app: it draws both pictures itself, and its half for a phone was never built. "
        "What it does prove, that the comparison can fail, run-frame-parity.sh on the Studio list proves too",
    "tools/jvm-harness/run-fleet-edges.sh":
        "needs a hand: seven of its lines (marked OPEN) fail until the fleet's owner has decided on each, and no app file "
        "under fleet/ may change before that. Once they are mended it goes on the Studio list beside fleet and leaves here",
}
CALL = re.compile(r"(?:\$here/|\$\(dirname \"\$0\"\)/|tools/)[\w./-]*run[\w-]*\.sh")


def read(root, path):
    """The file without its comment lines."""
    with open(os.path.join(root, path), encoding="utf-8", errors="replace") as f:
        return "\n".join(l for l in f.read().splitlines() if not l.lstrip().startswith("#"))


def scripts(root):
    found = glob.glob(os.path.join(root, "tools/jvm-harness/run-*.sh")) + glob.glob(os.path.join(root, "tools/*/run*.sh"))
    names = {os.path.relpath(p, root).replace(os.sep, "/") for p in found}
    return {n for n in names if not n.startswith("tools/cloud/") and n != RUN_ALL}


def calls(text, path):
    here = os.path.dirname(path)
    out = set()
    for m in CALL.findall(text):
        rest = re.sub(r'^(\$here|\$\(dirname "\$0"\))/', here + "/", m)
        out.add(os.path.normpath(rest).replace(os.sep, "/"))
    return out


def studio_list(root):
    names = set()
    for words in re.findall(r'^STUDIO_SUITES="([^"]*)"', read(root, RUN_ALL), re.M):
        names |= {w for w in words.split() if not w.startswith("$")}
    return {"tools/jvm-harness/run-%s.sh" % n for n in names}


def suite_blocks(root):
    """What each suite of run-tests.sh starts."""
    text = read(root, RUN_TESTS)
    text = text[text.index("for s in $SUITES"):]
    return {name: calls(body, RUN_TESTS) for name, body in re.findall(r"^ {8}([\w-]+)\)(.*?);;", text, re.M | re.S)}


def reached(root, start):
    """These scripts and all they start in turn."""
    done, todo = set(), set(start)
    while todo:
        p = todo.pop()
        if p in done or p == RUN_TESTS or not os.path.isfile(os.path.join(root, p)):
            continue
        done.add(p)
        todo |= studio_list(root) if p == RUN_ALL else calls(read(root, p), p)
    return done


def by_itself(root, blocks):
    start = set()
    for wf in glob.glob(os.path.join(root, ".github/workflows/*.yml")):
        text = read(root, os.path.relpath(wf, root))
        if not re.search(r"^  push:", text, re.M):
            continue
        body = text[text.find("\njobs:"):]          # a path that only starts the workflow is not run by it
        start |= calls(body, ".github/workflows/x")
        for asked in re.findall(r"^\s+suites:\s*([\w, -]+)$", body, re.M):
            for s in re.split(r"[ ,]+", asked.strip()):
                start |= blocks.get(s, set())
    return reached(root, start)


def problems(root, exceptions):
    blocks = suite_blocks(root)
    have, run = scripts(root), by_itself(root, blocks)
    out, notes, spared = [], [], set()
    for name, why in sorted(exceptions.items()):
        if name.startswith("suite "):
            group = reached(root, blocks.get(name[6:], set())) & have
        else:
            group = {name} & have
        if not why.strip():
            out.append("EXCEPTIONS: %s has no reason" % name)
        if not group:
            # Said, not failed: nothing is left to forget, and whoever removed the script need not know this file.
            notes.append("EXCEPTIONS: %s is not there any more; take it off" % name)
        elif group <= run:
            out.append("EXCEPTIONS: %s runs by itself now; take it off" % name)
        spared |= group
    for name in sorted(studio_list(root)):
        if not os.path.isfile(os.path.join(root, name)):
            out.append("%s is on the Studio list and is not there" % name)
    forgotten = sorted(have - run - spared)
    return out + ["%s runs in no list" % n for n in forgotten], notes, len(have), len(have & run), len((spared & have) - run)


def main():
    bad, notes, total, run, spared = problems(ROOT, EXCEPTIONS)
    for line in notes + bad:
        print(line)
    if bad:
        print("test lists: %d to mend, of %d test scripts. Put each on the list in %s." % (len(bad), total, RUN_ALL))
        return 1
    print("test lists: ok, %d scripts, %d run by themselves, %d excepted with a reason%s"
          % (total, run, spared, "; %d exceptions to take off" % len(notes) if notes else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
