#!/usr/bin/env python3
"""The count of a full emulator run by hand, for one from before its job "count" too: its parts against the test folder of its commit.

    python -B tools/cloud/sweep_count.py <folder the parts lie in> <commit>

    <folder>/avatar-emulator-<commit, 9 letters>-none-shard0 ... are read (where cloud-build.ps1 avatar-emu puts them: build/cloud).
    Run it in a worktree that knows the commit; nothing is checked out.

Prints "N classes: P passed, F failed, K known, R never ran", then the names of all that did not pass. A class no part has a line for
never ran, and neither did one whose line says that the emulator was dead before its first method. Exit 0 only when all is well.
Test: tools/cloud/test_class_result.py
"""
import glob
import io
import os
import re
import subprocess
import sys
import tarfile
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import class_result as c  # noqa: E402

FOLDER = "app/src/androidTest/java/cc/joycreator/avatar/emu"


def tell(text, whole):
    """The lines to print. text: the parts' classes.txt together; whole: the classes of the test folder."""
    text = re.sub(r"^FAIL ([\w.$#]+) \(it did not come to its end, the emulator died: .*; 0 methods run, 0 left out\)$",
                  r"NEVER RAN \1: the emulator was dead", text, flags=re.M)
    heard = {n.split("#")[0] for n in re.findall(r"^(?:PASS|PARTLY RUN|FAIL|NOT RUN|NEVER RAN|KNOWN FAULT, still there:) ([\w.$#]+)", text, re.M)}
    text += "".join("\nNEVER RAN %s: no part has a line for it" % n for n in whole if n not in heard)
    lines = [c.count(text, sorted(heard | set(whole)), whole)]
    for kind in ("FAIL", "NEVER RAN", "KNOWN FAULT, still there:", "PARTLY RUN", "NOT RUN"):
        lines += ["  " + line for line in text.split("\n") if line.startswith(kind + " ")]
    return lines


def main(args):
    if len(args) != 2:
        print(__doc__)
        return 2
    sha = subprocess.run(["git", "rev-parse", "--verify", args[1] + "^{commit}"], stdout=subprocess.PIPE, check=True).stdout.decode().strip()
    parts = sorted(glob.glob(os.path.join(glob.escape(args[0]), "avatar-emulator-%s-*-shard*" % sha[:9])))
    if not parts:
        print("no avatar-emulator-%s-...-shard folders in %s" % (sha[:9], args[0]))
        return 2
    with tempfile.TemporaryDirectory() as d:
        tar = subprocess.run(["git", "archive", sha, ":(top)" + FOLDER], stdout=subprocess.PIPE, check=True).stdout
        with tarfile.open(fileobj=io.BytesIO(tar)) as t:
            t.extractall(d, filter="data") if hasattr(tarfile, "data_filter") else t.extractall(d)
        whole = c.source(d)
    lines = tell("\n".join(c.read(os.path.join(p, "classes.txt")) for p in parts), whole)
    print("%d parts of %s" % (len(parts), sha[:9]))
    print("\n".join([lines[0].split(": ", 1)[1]] + lines[1:]))
    return 0 if lines[0].startswith("pass: ") else 1


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main(sys.argv[1:]))
