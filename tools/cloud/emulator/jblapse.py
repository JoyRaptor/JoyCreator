"""JB-TIMELAPSE: a drawing made over three visits, the app's process ended between them, keeps one time-lapse from its first mark on."""
import io
import sys
import time

from PIL import Image

import jbout as j
from jbout import check, find, say, sh, step, tap, ui

HOME = "no_backup/joybrush-timelapse"


def kept():
    """The pictures on the disk, in order."""
    return sorted(f.strip() for f in sh("run-as %s find %s -name '*.jpg'" % (j.PKG, HOME)).split("\n") if f.strip().endswith(".jpg"))


def paint(f):
    p = Image.open(io.BytesIO(j.adb("exec-out", "run-as", j.PKG, "cat", f, raw=True))).convert("L")
    return sum(p.histogram()[:150])


def visit(strokes, done):
    for _ in range(strokes):
        y = .1 + .12 * done
        j.stroke(.1, y, .9, y + .03, 600)
        done += 1
        for _ in range(40):
            time.sleep(1)
            if len(kept()) >= done:
                break
        check(len(kept()) == done, "stroke %d: %d pictures" % (done, len(kept())))
    return done


def leave():
    """Home, a moment for the save, and the process is ended."""
    j.key("KEYCODE_HOME")
    time.sleep(20)
    was = sh("pidof " + j.PKG).strip()
    sh("am force-stop " + j.PKG)
    time.sleep(2)
    check(bool(was) and not sh("pidof " + j.PKG).strip(), "the app's process (%s) is ended" % was)


def main():
    j.new_drawing()
    done = visit(3, 0)
    first = kept()[:1]
    for more in (2, 1):
        leave()
        check(j.reopen(kill=False), "the drawing opens again")
        done = visit(more, done)
    files = kept()
    check(files[:1] == first, "the first picture is still the first visit's")
    check(len({f.rsplit("/", 1)[0] for f in files}) == 1, "all in one time-lapse")
    much = [paint(f) for f in files]
    check(len(much) == 6 and much[0] > 0 and all(a < b for a, b in zip(much, much[1:])), "each shows more than the one before: %s" % much)
    j.files_menu()
    check(tap("Time-lapse"), "Files has Time-lapse")
    time.sleep(3)
    n = step("now, after three visits", look=True)
    bar = find("Time-lapse: slide", n)
    if check(bool(bar), "the bar is there"):
        j.tap_xy(bar.b[0] + int((bar.b[2] - bar.b[0]) * .04), bar.b[1] + int((bar.b[3] - bar.b[1]) * .35))
        time.sleep(2)
        step("its left end: the first mark", look=True)
        check(bool(find("slide to look back. Start", ui())), "the left end is the start")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
    j.finish()
