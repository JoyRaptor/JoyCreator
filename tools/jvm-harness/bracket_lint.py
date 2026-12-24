"""STU-8 C-3 (12-16): no new change to the clip list outside the one edit bracket.

Adding, removing or swapping a clip on the spine changes where every later clip starts. Inside the edit bracket
(beginStructuralEdit ... endStructuralEdit, or timingEdit) the layers after it move with their footage, the ripple
check offers the other answer, and the bracket's check confirms nothing is off its footage. Outside it, the layers
stay where they were, over the wrong footage: that is how replacing a clip's file and re-rendering an edited slide
went wrong until 12-16 (review section C).

This lint reads every method of FaditorEditorActivity and refuses one that calls removeClip / addClip without a
bracket of its own, unless it is on the list below with the reason it is safe. A new method on that list needs its
reason written down, which is the point.

Self-test first: a planted method that swaps a clip with no bracket must be refused, and the same method with a
bracket must pass. Run: bash tools/jvm-harness/run-bracket-lint.sh
"""
import re
import sys

PATH = "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java"

# Methods that touch the clip list without a bracket of their own, each with the reason (12-16).
ALLOWED = {
    "startSharedProject": "builds a fresh project from shared files before the editor shows it; no layer exists yet",
    "initProject": "loads the project; nothing is edited",
    "autoRelinkSiblings": "only called from applyRelink, inside its replaceSource bracket",
    "relinkSameFileNow": "only called from relinkSameFile, inside its bracket",
    "gapDeleteSelectedSegment": "gap-mode delete: the clip becomes a black spacer of the same length; nothing moves",
    "offerDrawingPaper": "a drawing just added is swapped for itself with or without its paper, same length; nothing moves",
    "syncTrailingBlankForOverhang": "the automatic black padding after the last clip; no layer lies after it",
    "addDualStreamLinkedPair": "the forward path adds no spine clip; the clip-list calls are its undo/redo, run inside "
                               "performUndo / performRedo's bracket",
    "splitLinkedPartnerAndRecord": "a split keeps every clip start; called from splitAtPlayhead",
    "healAtPlayhead": "joins two halves of one split; contiguous halves keep every start (a near-contiguous heal "
                      "changes the length by at most HEAL_NEAR_MS: a follow-up, not bracketed yet)",
}

MUTATION = re.compile(r"\.(removeClip|addClip)\(")
BRACKET = re.compile(r"\bbeginStructuralEdit\(|\btimingEdit\(")


def strip(s: str) -> str:
    """Comments and string literals blanked (same length), so braces and calls in them do not count."""
    out, i, n = [], 0, len(s)
    while i < n:
        if s.startswith("//", i):
            j = s.find("\n", i)
            j = n if j < 0 else j
            out.append(" " * (j - i)); i = j
        elif s.startswith("/*", i):
            j = s.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out.append(re.sub(r"[^\n]", " ", s[i:j])); i = j
        elif s[i] in "\"'":
            q, j = s[i], i + 1
            while j < n and s[j] != q:
                j += 2 if s[j] == "\\" else 1
            out.append(q + " " * (j - i - 1) + q); i = j + 1
        else:
            out.append(s[i]); i += 1
    return "".join(out)


def methods(src: str):
    """(name, first line, body) of every method directly inside the top-level class."""
    s = strip(src)
    depth, opened, found = 0, [], []
    for i, ch in enumerate(s):
        if ch == "{":
            depth += 1
            if depth == 2:
                opened.append(i)
        elif ch == "}":
            if depth == 2 and opened:
                b = opened.pop()
                head = s[max(0, b - 400):b]
                name = re.findall(r"(\w+)\s*\([^()]*(?:\([^()]*\)[^()]*)*\)\s*(?:throws[\w\s.,]+)?$", head)
                found.append((name[-1] if name else "?", src.count("\n", 0, b) + 1, s[b:i]))
            depth -= 1
    return found


def offenders(src: str):
    return [(n, line) for n, line, body in methods(src) if MUTATION.search(body) and not BRACKET.search(body)]


def self_test() -> list:
    bad = []
    planted = ("class A {\n  private void replaceIt(Timeline tl) {\n    tl.removeClip(0);\n    tl.addClip(0, c);\n  }\n"
               "  private void fine(Timeline tl) {\n    Map m = beginStructuralEdit();\n    tl.addClip(0, c);\n"
               "    endStructuralEdit(m, \"x\");\n  }\n  // tl.addClip( in a comment\n"
               "  private void quoted() { String s = \"tl.addClip(\"; }\n}\n")
    got = [n for n, _ in offenders(planted)]
    if got != ["replaceIt"]:
        bad.append("self-test: expected only the planted unbracketed method to be refused, got " + str(got))
    return bad


def main() -> int:
    bad = self_test()
    src = open(PATH, encoding="utf-8").read()
    found = offenders(src)
    names = {n for n, _ in found}
    for n, line in found:
        if n not in ALLOWED:
            bad.append(f"{n} (line {line}) changes the clip list outside the edit bracket: wrap the edit in "
                       f"beginStructuralEdit/endStructuralEdit (or timingEdit), or add it to ALLOWED with the reason")
    for n in sorted(set(ALLOWED) - names):
        print(f"note: {n} no longer needs its place on the list (bracketed or gone); remove it")
    for b in bad:
        print("FAIL: " + b)
    print(f"bracket lint: {len(found)} unbracketed clip-list methods, all on the list" if not bad
          else f"bracket lint: {len(bad)} problem(s)")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
