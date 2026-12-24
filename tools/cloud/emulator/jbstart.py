"""JBF-a: "Draw, or start from a photo" on an empty page, with real touches (jbfirst.fingers).

  python3 jbstart.py
"""
import time

import jbfinger as g
import jbfirst as f
import jbout as j
from jbout import check, find, pixels, shot, tap, ui

LINE = "Draw, or start from a photo"


def there(): return find(LINE, ui())


def comes(want, tries=6):
    """Whether the line is (or is not) there, given time to fade."""
    for _ in range(tries):
        if bool(there()) == want:
            return True
        time.sleep(1)
    return False


def quick(x, y, tool=0):
    """Down and up in two steps."""
    f.fingers([{0: (x, y, .5)}], tool=tool)


def across(n, tool):
    """A line that starts on the words and goes down and right."""
    w, h = j.size_now
    f.fingers([{0: (n.cx + w * .3 * i / 25, n.cy + h * .12 * i / 25, .6)} for i in range(26)], tool=tool)
    time.sleep(2.5)


def undo():
    tap("Undo", exact=True) or tap("Undo (or tap")
    time.sleep(2)


def walk():
    j.new_drawing()
    j.size_now = j.size()
    if not check(f.fingers_ready(), "the touch screen can be driven"):
        j.finish()
    check(comes(True), "a new page says: " + LINE)
    shot("empty_page")
    n = there()
    w, h = j.size_now
    for tool, who in ((0, "a finger"), (1, "a pen")):
        a = pixels()
        across(n, tool)
        b = pixels()
        shot("stroke_by_" + who.split()[1])
        check(comes(False, 2), "the line goes with a stroke by " + who)
        # paint where the stroke began (on the words), not only where it left them
        far = j.changed(a, b, box=(int(n.cx + w * .15), int(n.cy + h * .05), int(n.cx + w * .32), int(h * .7)))
        check(far > .001, "%s that starts on the words paints (%.2f %%)" % (who, 100 * far))
        undo()
        check(comes(True), "after Undo the page is empty and it is back")
        time.sleep(2)
        check(j.changed(a, pixels()) < .002, "and the page looks as it did")
    shot("back_after_undo")
    tap("Redo (or tap")
    check(comes(False), "Redo: gone again")
    undo()

    check(comes(True), "it is back before Kids")
    g.mode("Kids")
    check(comes(False), "Kids: not there")
    a = pixels()
    quick(n.cx, n.cy)
    time.sleep(3)
    check(j.in_jb(), "Kids: a tap there stays in the drawing")
    shot("kids")
    undo()
    k = find("Every finger paints. Hold", ui())
    if k:
        j.swipe(k.cx, k.cy, k.cx, k.cy, 2600)
        time.sleep(2)
    check(comes(True), "out of Kids it is back")

    tap("ask it to add layers")
    check(comes(False), "not under an open panel")
    j.back()
    check(comes(True), "and back when it closes")

    # a real phone has its file picker (the harness switches it off to skip the folder step)
    j.sh("pm enable com.android.documentsui; pm enable com.google.android.documentsui")
    for _ in range(20):             # it takes a while to be found again after being off
        time.sleep(3)
        got = j.sh("cmd package query-activities --brief -a android.intent.action.OPEN_DOCUMENT -c android.intent.category.OPENABLE -t 'image/*'")
        if "documentsui" in str(got): break
    print("  INFO file picker: %s" % str(got).strip().replace("\n", " ")[:200])
    a = pixels()
    j.tap_xy(n.cx, n.cy)            # down and up at once; the finger player above can take half a second on a slow emulator
    time.sleep(6)
    shot("the_photos")
    check(not j.in_jb(), "one tap opens the phone's photos (front: %s)" % j.front())
    j.back()
    time.sleep(2)
    if not j.in_jb():
        j.back()
        time.sleep(2)
    check(comes(True), "leaving the photos without one: the line is still there")
    check(j.changed(a, pixels()) < .002, "and the tap left no mark")
    j.crashes("the start line")
    j.finish()


if __name__ == "__main__":
    walk()
