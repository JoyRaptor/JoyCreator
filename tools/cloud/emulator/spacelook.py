"""How "Films and space" looks on the graffiti print, beside other rooms that have it: phone and tablet, normal and largest text.

  python3 spacelook.py    Emulator only: it wipes the app and the test folder. The pictures are for looking at.
"""
import sys
import time

if len(sys.argv) < 2 or sys.argv[1] != "page":
    sys.argv[1:] = ["page"]
import spacepage as s

j, sh, shot, check, h = s.j, s.sh, s.shot, s.check, s.h


def at(w, hi, d):
    sh("wm size %dx%d; wm density %d" % (w, hi, d))
    time.sleep(4)
    j.size_now, j.DENSITY = (w, hi), d / 160.


def main():
    s.m.start("films and space, its look")
    s.seed()
    for name, w, hi, d in (("phone", 1080, 2220, 420), ("tablet", 1600, 2560, 320), ("tablet sideways", 2560, 1600, 320)):
        at(w, hi, d)
        for size in ("1.0", "2.0"):
            s.a.font(size)
            s.page()
            shot("%s text %s" % (name, size))
            said = h.words()
            check(" of film" in said and "still fits" in said, "%s, text %s: the words are there" % (name, size))
    s.a.font("1.0")
    at(1080, 2220, 420)
    for room in ("spritelab", "vislab", "studio-new"):
        sh(s.a.DOOR + room)
        time.sleep(8)
        shot("beside it " + room)
    s.m.alive("films and space, its look")


sys.stdout.reconfigure(encoding="utf-8")
try:
    main()
except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
    import traceback
    traceback.print_exc()
    s.say("FAIL", "the walk itself stopped: %r" % e)
    shot("walk_stopped")
j.finish()
