"""The selection's action row never lies under the layer column (12-25).

Three lines are looped, then the layer column is opened over them: every button of the row must stay clear of what the
column brought, and the flips the short row folds away must work from More. Closing the column brings the whole row back.
"""
import sys
import time

import jbmess as m
import jbout as j
from jbout import changed, check, find, pixels, say, sh, step, tap, ui

ROW = ("Swap the selected lines", "Drag to make the selected lines", "Push or pull part", "Duplicate", "Delete", "Flip horizontal",
       "Flip vertical", "More actions for the selected")


def row(nodes): return [b for b in (find(k, nodes) for k in ROW) if b]
def hits(a, b): return a[0] < b[2] and b[0] < a[2] and a[1] < b[3] and b[1] < a[3]


def main():
    j.new_drawing()
    m.ink()
    m.stroke(.10, -.10, .90, -.06)      # high up, so the row stands beside the layer column
    time.sleep(5)
    m.stroke(.10, 0, .90, .10)
    m.stroke(.10, .20, .60, .20)
    time.sleep(2)
    m.select()
    for i in range(2):
        m.loop(-.03, -.16, 1.02, .30)
        time.sleep(2)
        before = step("lines selected", look=True)
        if find("More actions for the selected lines", before):
            break
        say("INFO", "loop %d took nothing" % (i + 1))
    if not check(bool(find("More actions for the selected lines", before)), "the row of actions for lines is up"):
        return
    whole = len(row(before))
    say("INFO", "%d buttons on the row" % whole)
    had = {(n.desc, n.text) for n in before}
    check(tap("Layers", before, exact=True), "the layer column opens")
    time.sleep(3)
    n = step("the column over a selection", look=True)
    mine = row(n)
    column = [c for c in n if (c.desc or c.text) and (c.desc, c.text) not in had and c not in mine and c.b[0] > j.size_now[0] // 2]
    say("INFO", "row %s; column %s" % ([(b.desc[:14], b.b) for b in mine], [(c.desc[:14], c.b) for c in column]))
    check(bool(column), "the column's own controls are found")
    check(find("More actions for the selected lines", n) is not None, "More is still on the row")
    check(not any(hits(b.b, c.b) for b in mine for c in column), "no button of the row lies under the column")
    check(all(b.b[0] >= 0 and b.b[2] <= j.size_now[0] for b in mine), "the row is on the screen")
    a = pixels()
    if not find("Flip vertical", n):
        tap("More actions for the selected lines", n)
        check(tap("Flip vertical"), "More offers the flip the short row left out")
    else:
        tap("Flip vertical", n)
    time.sleep(3)
    check(changed(a, pixels()) > .0005, "the flip turns the lines")
    tap("Layers", exact=True)
    time.sleep(3)
    check(len(row(step("the column put away", look=True))) == whole, "with the column away the whole row is back")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
