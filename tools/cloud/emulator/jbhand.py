"""JB-sel2: a new user's first minutes with a photo and a board.

  1. A brush in the hand, a photo brought in, the tick: the brush is back and the next stroke paints.
  2. The same, let go with a tap beside the photo.
  3. Select chosen by the person stays after the tick.
  4. Animation board: the words stay on the page until the drag; a tap makes no board.
"""
import os
import sys
import time

import jbout as j
from jbout import changed, check, find, pixels, say, sh, step, stroke, tap, tap_xy, ui

HINT = "Drag out where the board goes"
TICK = "Done: let go of the selection"


def bring():
    """photo.png on the page over a brush, as the picker's answer; the page as it then looks."""
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    sh("logcat -c")
    sh("am start -n %s --es jb_test_import hand.png" % j.JB)
    for _ in range(40):
        time.sleep(1)
        if "placed 1 of 1" in sh("logcat -d -s JoyBrushImport"):
            break
    time.sleep(4)
    n = ui()
    return check(bool(find(TICK, n)), "the photo is placed and selected")


def paints(what):
    """One stroke; whether it painted, and that it made no selection."""
    a = pixels()
    stroke(.3, .75, .7, .8)
<<<<<<< HEAD
    time.sleep(1)
    n = step(what, look=True)
    check(not find(TICK, n) and not find("no paint inside", n) and changed(a, pixels()) > 0, what + ": the next stroke paints")
=======
    time.sleep(3)
    said = [x for x in sh("logcat -d").split("\n") if "no paint inside that selection" in x]
    n = step(what, look=True)
    check(not find(TICK, n) and not said and changed(a, pixels()) > 0, what + ": the next stroke paints")
>>>>>>> 735655dca2 (JoyBrush: the brush comes back once a brought-in photo is let go, and a new board says what to do until it is dragged out (JB-sel2))


def main():
    j.png("/tmp/hand.png", 1000, 700, (255, 140, 0))
    j.new_drawing()
    j.push("/tmp/hand.png", "hand.png")
    if bring():
        tap(TICK)
        time.sleep(2)
        paints("after the tick")
    if bring():
        w, h = j.size()
        tap_xy(w // 2, int(h * .8))
        time.sleep(2)
        paints("after a tap beside it")
    if bring():
        n = ui()
        if check(tap("tap a line to pick it", n), "Select is tapped"):
            j.back()
            tap(TICK)
            time.sleep(2)
            stroke(.3, .75, .7, .8)
<<<<<<< HEAD
            time.sleep(1)
            n = step("select kept", look=True)
            check(bool(find("no paint inside", n) or find(TICK, n)), "Select the person asked for is still in the hand")
=======
            time.sleep(2)
            step("select kept", look=True)
            check("no paint inside that selection" in sh("logcat -d"), "Select the person asked for is still in the hand")
>>>>>>> 735655dca2 (JoyBrush: the brush comes back once a brought-in photo is let go, and a new board says what to do until it is dragged out (JB-sel2))
    j.new_drawing()
    if check(tap("boards, rulers and guides"), "the boards menu opens") and check(tap("Animation board"), "Animation board is chosen"):
        time.sleep(8)
        check(bool(find(HINT, step("board chosen", look=True))), "eight seconds on, the words still say what to do")
        w, h = j.size()
        tap_xy(w // 2, h // 2)
        time.sleep(2)
        n = step("board tapped", look=True)
        check(bool(find(HINT, n)) and not find("New board", n), "a tap makes no board and the words stay")
        j.swipe(int(w * .3), int(h * .35), int(w * .8), int(h * .6), 900)
        time.sleep(3)
        check(bool(find("New board", step("board dragged", look=True))), "a drag asks for its name")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
