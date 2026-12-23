"""The hover widget's promise list and its tests must cover each other (owner, 12-22: the floating recorder is never lost).

Fails when a line of tasks/HOVER_WIDGET_CONTRACT.md has neither a test (@Covers) nor "(hand)", when a test names a line that
is not on the list, or when the list has fewer lines than it has ever had (LINES below only goes up).
"""
import pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
LINES = 115   # raise it when lines are added; a line is never taken away

text = (ROOT / "tasks/HOVER_WIDGET_CONTRACT.md").read_text(encoding="utf8")
lines = {m[1]: m[2] for m in re.finditer(r"^- \*\*([A-Z]\d+)\*\* (.*)$", text, re.M)}
tests = {}
HERE = ROOT / "app/src/androidTest/java/com/fadcam/fadrec/ui"
for f in [*HERE.glob("Hover*Test.java"), *HERE.glob("Fan*Test.java")]:
    src = f.read_text(encoding="utf8")
    for m in re.finditer(r"@Test @Covers\(\{?([^)}]*)\}?\)\s*public void (\w+)", src):
        for i in re.findall(r'"(\w+)"', m[1]):
            tests.setdefault(i, []).append(f"{f.stem}.{m[2]}")
    if len(re.findall(r"@Test\b", src)) != len(re.findall(r"@Test @Covers", src)):
        sys.exit(f"{f.name}: a test does not say which line it proves (@Covers), or a test was switched off")
    if "@Ignore" in src:
        sys.exit(f"{f.name}: a contract test is switched off (@Ignore)")

bad = [f"{i}: no test and not marked (hand): {t}" for i, t in lines.items() if i not in tests and "(hand)" not in t]
bad += [f"{i}: {', '.join(t)} proves a line that is not on the list" for i, t in tests.items() if i not in lines]
if len(lines) < LINES:
    bad.append(f"the list has {len(lines)} lines, it had {LINES}: a promise was taken away")
print("\n".join(bad) if bad else f"hover widget: {len(lines)} lines, {len(tests)} proved by tests, "
      f"{sum('(hand)' in t and i not in tests for i, t in lines.items())} by hand")
sys.exit(bool(bad))
