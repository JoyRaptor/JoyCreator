#!/usr/bin/env python3
"""Job 20 (run 47243771346): the English ratchet must also see dialog button words, tooltips and typed-plus-number
texts in code. Run: python -B tools/test_check_hardcoded_english_buttons.py"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_hardcoded_english as c

bad = []
def check(name, ok):
    print(("ok   " if ok else "FAIL ") + name)
    if not ok: bad.append(name)

def n(line):
    return c.count_line(line)

check("positive button word counts", n('.setPositiveButton("Save", (d, w) -> go())') == 1)
check("negative button word counts", n('.setNegativeButton("Cancel", null)') == 1)
check("neutral button word counts", n('.setNeutralButton("Copy Error", (d, w) -> x())') == 1)
check("Kotlin button word counts", n('.setNegativeButton("Close") { _, _ -> finish() }') == 1)
check("button by string id is fine", n('.setNegativeButton(R.string.cancel, null)') == 0)
check("button by getString is fine", n('.setNegativeButton(getString(R.string.cancel), null)') == 0)
check("tooltip counts", n('card.setTooltipText("Choose where your work is kept");') == 1)
check("subtitle counts", n('bar.setSubtitle("Your drawing")') == 1)
check("typed text plus a value counts", n('label.setText("Current Size: " + sizeLabel);') == 1)
check("value then typed text still fine to leave (no leading words)", n('hd.setText("x" + hold);') == 0)
check("plain symbol button is fine", n('.setPositiveButton("✓", null)') == 0)
check("L18-ok is skipped", n('.setNegativeButton("Cancel", null) // L18-ok: test') == 0)
check("old patterns still count", n('t.setText("Hello there")') == 1)
check("comment lines skipped", n('// .setNegativeButton("Cancel", null)') == 0)
sys.exit(1 if bad else 0)
