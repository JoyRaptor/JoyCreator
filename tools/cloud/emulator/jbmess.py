"""JoyBrush made a mess of on purpose: selections, editable lines and layers, with Undo, Home and a kill in the middle.

  python3 jbmess.py <walk> [<walk> ...]    walks: select, lines, layers, clips, kill. Several share one emulator run.

Built on jbout.py (its step(), checks and result file). The rule each check asks: what a person drew is still there, one
press takes back one thing, and a refusal says why.
"""
import math
import sys
import time

import jbout as j
from jbout import adb, back, changed, check, find, layer_menu, menu_row, open_layers, pixels, say, sh, shot, step, stroke, swipe, tap, tap_xy, ui

MORE = "More actions"
SELECT = "tap a line to pick it"
BRUSH = "tap again for the brushes"


def path(pts):
    """One finger along the points."""
    cmd = []
    for i, (x, y) in enumerate(pts):
        cmd.append("input motionevent %s %d %d" % ("DOWN" if i == 0 else "UP" if i == len(pts) - 1 else "MOVE", x, y))
    sh("; ".join(cmd), 300)                         # cut off before the UP, the touch would be cancelled and the line lost


def at(fx, fy):
    x0, y0, x1, y1 = j.page_box(*j.size_now)
    return x0 + (x1 - x0) * fx, y0 + (y1 - y0) * fy


def loop(fx0, fy0, fx1, fy1, n=24):
    """A loop round a part of the page, in fractions of its middle."""
    (x0, y0), (x1, y1) = at(fx0, fy0), at(fx1, fy1)
    cx, cy, rx, ry = (x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2, (y1 - y0) / 2
    path([(cx + rx * math.cos(2 * math.pi * k / n), cy + ry * math.sin(2 * math.pi * k / n)) for k in range(n + 1)])
    time.sleep(2)


def take(what, wait=1.0):
    """Take a tool in hand; a second tap opens its settings, so those are put away again."""
    n = ui()
    if not tap(what, n, wait=wait):
        return False
    return True


def ink():
    take(BRUSH)
    n = ui()
    if find("Hold for its settings.", n) or find("Done: put the brushes away", n):
        back()


def select():
    take(SELECT)
    n = ui()
    if find("Paste lines", n) or find("Select all lines", n) or find("Dim the rest", n):
        back()


def deselect():
    x, y = at(1.0, 0.0)
    tap_xy(x, y)
    time.sleep(1.5)


class Hist:
    """The Undo and Redo buttons, found once: pressing by place is quick enough to be a person mashing."""

    def __init__(self):
        n = ui()
        self.u, self.r = find("Undo (or tap", n), find("Redo (or tap", n)

    def press(self, b, times, gap=0.0):
        for _ in range(times):
            tap_xy(b.cx, b.cy)
            time.sleep(gap)
        time.sleep(2.5)

    def undo(self, times=1, gap=0.6): self.press(self.u, times, gap)
    def redo(self, times=1, gap=0.6): self.press(self.r, times, gap)


def watch(name, times=(1, 3, 5, 5)):
    """Pictures while a change settles: the emulator's first line edit builds its programs in software, which takes a while."""
    for k, t in enumerate(times):
        time.sleep(t)
        shot("%s_%d" % (name, k))


def same(a, b, words, allow=.0006):
    d = changed(a, b)
    return check(d < allow, "%s (%.2f %% different)" % (words, d * 100))


def undo_until(h, want, most, words, exact=None):
    """Press Undo until the page is [want]; more presses than [exact] is a step nobody made."""
    n = 0
    while n < most and changed(want, pixels()) >= .0006:
        h.undo()
        n += 1
    ok = changed(want, pixels()) < .0006
    check(ok and (exact is None or n <= exact), "%s: %d Undo%s%s" % (words, n, "" if exact is None else " (%d expected)" % exact, "" if ok else ", and the page is NOT back"))
    return n


def three_lines():
    ink()
    stroke(.10, .20, .90, .20)
    time.sleep(5)
    stroke(.10, .40, .90, .40)
    stroke(.10, .60, .90, .60)
    time.sleep(2)


def walk_select():
    """Selections: of nothing, of everything, off the page and back, two in a row, with tools and layers changed under it."""
    j.new_drawing()
    blank = pixels()
    select()
    loop(.2, .75, .6, .95)
    n = step("loop round nothing on an empty page")
    check(not find(MORE, n) or bool(find("paint here", n)), "a loop round nothing leaves no box to work on")
    say("INFO", "words: " + j.note_words(n))
    deselect()
    three_lines()
    deselected = pixels()
    check(changed(blank, deselected) > .001, "three lines are on the page")
    h = Hist()

    select()
    loop(-.05, .05, 1.02, .75)
    n = step("loop round everything")
    check(bool(find(MORE, n)), "a loop round all three lines selects them")
    x, y = at(.5, .40)
    swipe(x, y, x, y - 900, 900)
    watch("off_the_page")
    step("moved up off the page")
    off = pixels()
    h.undo()
    deselect()
    ink()
    time.sleep(1)
    same(deselected, pixels(), "moved off the page and one Undo: all three lines are back")
    h.redo()
    time.sleep(1)
    shot("redo off the page")
    h.undo()
    same(deselected, pixels(), "Redo and Undo again: still exact")
    say("INFO", "off the page changed %.2f %%" % (changed(deselected, off) * 100))

    # two selections in a row, no tap between
    select()
    loop(-.05, .10, 1.02, .30)
    loop(-.05, .52, 1.02, .70)
    n = step("second loop straight after the first")
    check(bool(find(MORE, n)), "a second loop straight after the first selects its own line")
    h2 = Hist()
    tap("Delete", n)
    time.sleep(2)
    step("deleted the second")
    d = changed(deselected, pixels())
    check(d > .0003, "Delete takes the selected line (%.2f %%)" % (d * 100))
    h2.undo()
    n = step("undo of the delete")
    check(bool(find(MORE, n)), "Undo after Delete brings the line back selected")
    deselect()
    ink()
    same(deselected, pixels(), "Undo after Delete: exact")

    # another tool taken with a selection up (Brush itself changes the selected lines' brush, so the eraser is taken)
    select()
    loop(-.05, .05, 1.02, .75)
    tap("Eraser")
    n = step("eraser with a selection up")
    say("INFO", "eraser with a selection up: " + ("still selected" if find(MORE, n) else "selection put down"))
    select()
    deselect()
    ink()
    same(deselected, pixels(), "taking another tool with a selection up changes nothing")
    select()
    loop(-.05, .05, 1.02, .75)
    open_layers()
    tap("Add a layer above")
    n = step("a layer added with a selection up")
    check(not find(MORE, n), "a new layer puts the selection down")
    ink()
    stroke(.10, .85, .90, .85)
    time.sleep(2)
    withnew = pixels()
    h3 = Hist()
    h3.undo(2)
    same(deselected, pixels(), "stroke and new layer: two Undo")
    h3.redo(2)
    same(withnew, pixels(), "and two Redo")

    # leave with a selection up, come back; then a kill with one up
    h3.undo(2)
    select()
    loop(-.05, .05, 1.02, .75)
    x, y = at(.5, .40)
    swipe(x, y, x, y + 150, 700)
    time.sleep(2)
    j.key("KEYCODE_HOME")
    time.sleep(3)
    sh("am start -n " + j.JB)
    time.sleep(4)
    n = step("back after Home with a selection up")
    deselect()
    ink()
    time.sleep(1)
    moved = pixels()
    check(changed(blank, moved) > .001, "the moved lines are there after Home")
    select()
    loop(-.05, .10, 1.02, .90)
    x, y = at(.5, .50)
    swipe(x, y, x, y + 60, 700)
    time.sleep(1)
    j.key("KEYCODE_HOME")
    time.sleep(4)
    sh("am force-stop " + j.PKG)
    check(j.reopen(), "opens after a kill with a selection up")
    step("killed with a selection up", look=True)
    check(changed(blank, pixels()) > .001, "the lines are there after the kill")


def walk_lines():
    """Editable lines: a dot, a very long one, hundreds; half erased, recoloured, mirrored, bent; hidden and locked layers."""
    j.new_drawing()
    blank = pixels()
    ink()
    x, y = at(.5, .1)
    tap_xy(x, y)                                    # a line with one point
    time.sleep(6)
    dot = pixels()
    say("INFO", "a tap with the brush changed %.3f %% of the page" % (changed(blank, dot, step=1) * 100))
    select()
    loop(.3, .02, .7, .18)
    n = step("loop round a dot")
    if find(MORE, n):
        h = Hist()
        b = pixels()
        tap("Mirror", n) or tap("Flip", n)
        time.sleep(1)
        tap("Duplicate")
        time.sleep(1)
        step("a dot flipped and copied")
        h.undo(2)
        j.crashes("dot")
    deselect()

    # one very long line in one touch; it sets off at full speed, or a slow emulator holds it still and the colour picker opens
    ink()
    x0, y0 = at(.05, .25)
    x1, y1 = at(.95, .70)
    pts = []
    for k in range(200):
        t = k / 199.0
        pts.append((x0 + (x1 - x0) * (.5 + .5 * math.sin(t * 60)), y0 + (y1 - y0) * t))
    path(pts)
    time.sleep(4)
    scribble = pixels()
    step("one long scribble")
    check(changed(dot, scribble) > .01, "a long scribble is drawn")
    select()
    x, y = at(.5, .35)
    loop(-.1, .2, 1.1, .8)
    n = step("the scribble selected")
    check(bool(find(MORE, n)), "the scribble can be selected")
    h = Hist()
    a = at(.4, .45)
    swipe(a[0], a[1], a[0] + 80, a[1] + 80, 700)
    watch("scribble_moved")
    swipe(a[0] + 80, a[1] + 80, a[0], a[1], 700)
    watch("scribble_back", (1, 3))
    step("moved and moved back")
    h.undo()
    shot("scribble_undo_1")
    h.undo()
    shot("scribble_undo_2")
    deselect()
    step("let go")
    ink()
    same(scribble, pixels(), "the scribble moved twice, two Undo: exact")

    # two hundred quick lines, all selected, moved twice in a hurry, undone
    for k in range(200):
        fx, fy = (k % 20) / 20.0, .30 + (k // 20) * .05
        stroke(fx, fy, fx + .03, fy + .03, 40)
    time.sleep(4)
    page = pixels()
    step("two hundred lines")
    select()
    tap(SELECT)
    n = step("select settings")
    t0 = time.time()
    check(menu_row("Select all lines", n), "Select all lines is in Select's settings")
    n = step("all lines selected")
    check(bool(find(MORE, n)), "two hundred lines are selected")
    a = at(.5, .45)
    swipe(a[0], a[1], a[0], a[1] + 60, 250)
    swipe(a[0], a[1] + 60, a[0] + 40, a[1] + 60, 250)
    time.sleep(6)
    step("moved twice in a hurry", look=True)
    j.crashes("two hundred lines moved")
    h = Hist()
    tap("Delete")
    time.sleep(4)
    step("all deleted")
    h.undo(3)
    time.sleep(3)
    deselect()
    ink()
    time.sleep(2)
    same(page, pixels(), "two hundred lines moved twice and deleted, three Undo: exact")

    # hidden and locked layers hold on to their lines, in words
    n = layer_menu()
    check(menu_row("Lock", n), "the layer can be locked")
    back() if find("Delete layer") else None
    locked = pixels()
    select()
    loop(-.1, .2, 1.1, .8)
    n = step("loop on a locked layer")
    if find(MORE, n):
        h = Hist()
        tap("Delete", n)
        time.sleep(2)
        n = step("delete on a locked layer")
        say("INFO", "words: " + j.note_words(n))
    deselect()
    ink()
    same(locked, pixels(), "a locked layer's lines stay")
    n = layer_menu()
    menu_row("Unlock", n)
    back() if find("Delete layer") else None

    # clear the layer, one Undo
    n = layer_menu()
    h = Hist()
    before = pixels()
    if menu_row("Clear layer", n):
        time.sleep(3)
        back() if find("Delete layer") else None
        check(changed(blank, pixels()) < .002, "Clear layer empties the page")
        h.undo()
        time.sleep(2)
        same(locked, pixels(), "Clear layer: one Undo brings two hundred lines back")

    keep = pixels()
    j.key("KEYCODE_HOME")
    time.sleep(5)
    check(j.reopen(), "a page of lines opens again")
    step("page of lines reopened", look=True)
    same(keep, pixels(), "two hundred lines and a scribble after leaving and a kill", allow=.004)


def walk_layers():
    """Layers: forty of them, copied, merged, thrown away in a hurry, the last one deleted, a very long name; all undone."""
    j.new_drawing()
    three_lines()
    base = pixels()
    n = open_layers()
    plus = find("Add a layer above", n)
    for k in range(40):
        tap_xy(plus.cx, plus.cy)
        time.sleep(.25)
        if k % 10 == 9:
            stroke(.1 + k * .02, .7, .2 + k * .02, .95, 200)
            time.sleep(1)
    time.sleep(3)
    n = step("forty layers added in a hurry", look=True)
    j.crashes("forty layers")
    say("INFO", "words after forty: " + j.note_words(n))
    full = pixels()
    h = Hist()
    check(changed(base, full) > .0005, "four strokes went onto their own layers")
    n = undo_until(h, base, 60, "forty layers and four strokes taken back")
    h.redo(n)
    time.sleep(2)
    same(full, pixels(), "and put back by as many Redo")

    # merge and duplicate from the menu, twice as fast as they can answer
    n = layer_menu()
    d = find("Duplicate", n, True)
    if d:
        tap_xy(d.cx, d.cy)
        tap_xy(d.cx, d.cy)
        time.sleep(3)
        step("Duplicate tapped twice")
        back() if find("Delete layer") else None
        same(full, pixels(), "copies of a layer look the same", allow=.004)
    n = layer_menu()
    if check(menu_row("Merge down", n), "Merge down is in the menu"):
        time.sleep(3)
        step("merged down")
        same(full, pixels(), "Merge down keeps the picture", allow=.004)
    n = layer_menu()
    if menu_row("Flatten Lower", n) or menu_row("Flatten", layer_menu()):
        time.sleep(5)
        n = step("flattened", look=True)
        same(full, pixels(), "Flatten keeps the picture", allow=.006)
        say("INFO", "words: " + j.note_words(n))
        for w in ("Cancel", "Keep the layers"):
            tap(w, n, True)

    # a very long name
    n = layer_menu()
    f = find("Layer name", n) or next((x for x in n if x.cls == "EditText"), None)
    if check(f is not None, "a layer can be named"):
        tap_xy(f.cx, f.cy)
        time.sleep(1)
        sh("input text " + "Sky_and_clouds_" * 20)
        time.sleep(1)
        step("a very long layer name", look=True)
        j.key("KEYCODE_ENTER")
        time.sleep(1)
        back() if find("Delete layer") else None
        step("after the long name", look=True)

    # delete until none can go
    said = ""
    for k in range(60):
        n = layer_menu()
        if not n or not find("Delete layer", n):
            menu_row("Delete layer", n) if n else None
        else:
            menu_row("Delete layer", n)
        cells = [x for x in ui(1) if "tap to paint on it" in x.desc or "tap again for its options" in x.desc]
        said = j.note_words()
        if len(cells) <= 1 and k > 3:
            break
    n = step("down to the last layer", look=True)
    n = layer_menu()
    menu_row("Delete layer", n)
    time.sleep(1)
    n = step("the last layer deleted", look=True)
    say("INFO", "deleting the last layer said: %s" % (j.note_words(n) or said))
    back() if find("Delete layer") else None
    ink()
    a = pixels()
    stroke(.1, .5, .9, .5)
    time.sleep(2)
    check(changed(a, pixels()) > .0003, "there is still a layer to paint on")
    j.crashes("deleting layers")


def walk_clips():
    """A layer held over a clip and let go in it, its note and the note's Undo; merging a layer that cuts through the paper."""
    import threading
    j.new_drawing()
    stroke(.1, .3, .9, .32)
    open_layers()
    for y in (.45, .6):
        tap("Add a layer above")
        stroke(.1, y, .9, y + .02)
        time.sleep(1)

    def cell(name, n=None):
        return find(name + " \u2014 ", n or ui())

    def menu(name):
        tap(name + " \u2014 ")
        n = ui()
        if not find("Delete layer", n):
            tap(name + " \u2014 ", n)
            n = ui()
        return n

    def cells():
        n = sorted((x for x in ui() if x.desc.startswith("Layer ") and " \u2014 tap to" in x.desc), key=lambda x: x.cy)
        return [x.desc.split(" \u2014 ")[0] for x in n]

    check(menu_row("Clip to layer below", menu("Layer 2")), "Layer 2 can be clipped to Layer 1")
    back() if find("Delete layer") else None
    n = step("Layer 2 is clipped to Layer 1", look=True)
    before = cells()
    top, mid = cell("Layer 3", n), cell("Layer 2", n)
    if not check(top and mid and mid.cy > top.cy, "three layers in the column: %s" % before):
        return
    dy = mid.cy - top.cy
    hold_it = "; ".join(["input motionevent DOWN %d %d" % (top.cx, top.cy), "sleep 1.5"]
                        + ["input motionevent MOVE %d %d" % (top.cx, top.cy + dy * k / 6) for k in range(1, 7)]
                        + ["sleep 6", "input motionevent UP %d %d" % (top.cx, top.cy + dy)])
    t = threading.Thread(target=lambda: sh(hold_it, 90))
    t.start()
    time.sleep(6)
    shot("held_over_the_clip")
    t.join()
    n = ui()
    shot("let_go_in_the_clip")
    say("INFO", "words: " + j.note_words(n))
    check(cells() == [before[1], before[0], before[2]], "Layer 3 went under Layer 2: %s" % cells())
    pill = find("Undo", n, True)
    if check(pill is not None, "the note has an Undo"):
        # The note stays five seconds and reading the screen takes as long: put it back, drop it again and tap by place.
        Hist().undo()
        check(cells() == before, "one Undo puts the layer back: %s" % cells())
        sh(hold_it.replace("sleep 6", "sleep 1") + "; sleep 1.5; input tap %d %d" % (pill.cx, pill.cy), 90)
        time.sleep(3)
        shot("the_note_s_Undo")
        check(cells() == before, "it put the layer back: %s" % cells())

    check(menu_row("Unclip", menu("Layer 2")), "Layer 2 is unclipped: nothing merges into a clipped layer")
    back() if find("Delete layer") else None
    check(menu_row("Blend: Normal  \u203a", menu("Layer 3")), "Layer 3 has a blend mode")
    step("the blend modes")
    for _ in range(6):
        n = ui()
        rows = [x for x in n if x.desc.startswith("Blend mode ")]
        if find("Blend mode Erase below", n) or not rows:
            break
        swipe(rows[0].cx, rows[-1].cy, rows[0].cx, rows[0].cy, 600)
        time.sleep(1)
    check(tap("Blend mode Erase below", n), "Erase below can be picked")
    step("after picking")
    back() if find("Erase below") or find("Delete layer") else None
    page = pixels()
    for words, keeps in (("Keep the layers", True), ("Merge anyway", False)):
        menu_row("Merge down", menu("Layer 3"))
        time.sleep(1.5)
        n = step("merging a cut asks", look=True)
        check(find("This would change your picture", n) is not None, "merging a layer that cuts through the paper asks first")
        check(tap(words, n, True, 2.5), words + " is a button")
        got = cells()
        if keeps:
            check(got == before, "the layers are kept: %s" % got)
            same(page, pixels(), "and the picture too")
        else:
            check(len(got) == 2, "merged: %s" % got)
            step("merged anyway", look=True)
            h = Hist()
            h.undo()
            check(cells() == before, "one Undo brings the layer back")
            same(page, pixels(), "and the picture")
    j.crashes("clips and cuts")


def walk_kill():
    """Killed with no warning while layers and lines are being changed: the drawing opens and is whole."""
    j.new_drawing()
    three_lines()
    time.sleep(17)                                  # the drawing saves itself 15 s after the last stroke
    base = pixels()
    n = layer_menu()
    d = find("Duplicate", n, True)
    if d:
        tap_xy(d.cx, d.cy)
    sh("am force-stop " + j.PKG)
    check(j.reopen(), "opens after a kill during Duplicate")
    step("killed during Duplicate", look=True)
    same(base, pixels(), "the three lines are there", allow=.004)
    n = layer_menu()
    menu_row("Merge down", n) or menu_row("Freeze layer", layer_menu())
    sh("am force-stop " + j.PKG)
    check(j.reopen(), "opens after a kill during Merge down or Freeze")
    step("killed during Merge", look=True)
    same(base, pixels(), "the three lines are still there", allow=.004)
    select()
    loop(-.05, .05, 1.02, .75)
    tap("Delete")
    time.sleep(.3)
    sh("am force-stop " + j.PKG)
    check(j.reopen(), "opens after a kill just after Delete")
    step("killed just after Delete", look=True)
    j.crashes("killed")


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    for name in sys.argv[1:]:
        say("INFO", "---- " + name)
        try:
            WALKS[name]()
        except SystemExit:
            raise
        except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
            import traceback
            traceback.print_exc()
            say("FAIL", "the walk '%s' itself stopped: %r" % (name, e))
            shot("walk_stopped")
    j.finish()
