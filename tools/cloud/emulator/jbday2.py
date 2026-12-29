"""DAY-2, 3 and 4: a photo by holding the layer column's +, a highlighter over written lines, and the page cropped.

  The + held offers photos, the camera, a paste and files; "From your photos" leaves for the phone's photo picker. The
  Highlighter in black offers yellow; over an ink line the line stays dark and beside it the page is yellow. Cropping: the
  page's edges can be dragged, the whole page is then the smaller one, one Undo brings the old size back.
"""
import sys
import time

import jbmess as m
import jbout as j
from jbout import back, check, find, front, hold, pixels, say, sh, step, swipe, tap, ui


def at(x, y):
    """The colour at a place of the page, in fractions of it."""
    w, h, d = pixels()
    px, py = m.at(x, y)
    x, y = px / w, py / h
    o = (int(h * y) * w + int(w * x)) * 4
    return tuple(d[o:o + 3])


def banner_button():
    """The banner's button by its cyan rim in a picture: reading the screen as text takes longer than the banner stays."""
    w, h, d = pixels()
    xs, ys = [], []
    for y in range(int(h * .74), int(h * .97), 3):
        for x in range(int(w * .25), w, 3):
            o = (y * w + x) * 4
            r, g, b = d[o], d[o + 1], d[o + 2]
            if r < 90 and g > 150 and b > 170:
                xs.append(x)
                ys.append(y)
    if len(xs) < 20:
        return None
    return (min(xs) + max(xs)) // 2, (min(ys) + max(ys)) // 2


def main():
    j.new_drawing()
    tap("Layers", exact=True)
    if not find("Add a layer above"):         # it was open: that tap closed it
        tap("Layers", exact=True)
    check(hold("Add a layer above"), "the + is held")
    n = step("the + held", look=True)
    check(all(find(k, n) for k in ("From your photos", "Take a photo", "Paste a picture", "From files")), "four ways a picture comes in")
    # the harness switches the file browser off to skip the folder step; with no photo picker either, nothing could open
    sh("pm enable com.android.documentsui; pm enable com.google.android.documentsui")
    time.sleep(2)
    tap("From your photos", n, wait=6)
    who = front()
    step("the phone's photo picker", look=True)
    say("INFO", "asked for photos: %s" % who)
    check(not j.in_jb(), "the phone's own pictures open (a phone without a photo picker shows its file browser)")
    for _ in range(3):
        if j.in_jb():
            break
        back()
    check(j.in_jb(), "and back again with nothing picked")

    j.new_drawing()
    m.three_lines()
    dark = at(.5, .4)
    check(j.pick_brush("Highlighter"), "there is a Highlighter")
    at_ = banner_button()
    say("INFO", "the banner's button: %s" % (at_,))
    if at_:
        j.tap_xy(*at_)
    time.sleep(1)
    step("the highlighter in yellow", look=True)
    m.stroke(.3, .4, .8, .4)
    time.sleep(3)
    step("highlighted", look=True)
    over, beside = at(.5, .4), at(.5, .407)
    say("INFO", "line %s, highlighted %s, beside it %s" % (dark, over, beside))
    check(sum(over) < 200, "the words under it stay dark")
    check(beside[0] > 200 and beside[1] > 180 and beside[2] < 190, "black offers yellow, and beside the words the page is yellow")

    tap("ask it to add layers")
    n = ui()
    if not find("Crop or resize", n):
        tap("Files", n)
    check(tap("Crop or resize", wait=3), "Files has Crop or resize the page")
    n = step("ready to crop", look=True)
    hs = [x for x in n if x.desc.startswith("Drag to resize")]
    say("INFO", "handles: %s" % [(x.cx, x.cy) for x in hs])
    def size(ns):       # how tall the page stands on the screen, by its handles
        ys = [x.cy for x in ns if x.desc.startswith("Drag to resize")]
        return max(ys) - min(ys) if ys else None
    was = size(n)
    if check(len(hs) >= 4, "the page's edges can be dragged"):
        low = max(hs, key=lambda x: (x.cy, -abs(x.cx - j.size_now[0] / 2)))
        swipe(low.cx, low.cy, low.cx, low.cy - j.size_now[1] // 4, 900)
        time.sleep(3)
        n = step("cropped", look=True)
        now = size(n)
        say("INFO", "page %s, then %s" % (was, now))
        check(was and now and now < was - 100, "the page is shorter")
        tap("Undo (or tap", n)
        time.sleep(3)
        check(abs((size(ui()) or 0) - was) < 8, "one Undo brings the old size back")
    check(j.in_jb(), "JoyBrush is still in front")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
    j.finish()
