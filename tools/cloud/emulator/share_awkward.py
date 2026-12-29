"""Files a badly behaved app shares in (12-25): no name, no type or the wrong one, no size, nothing in them, half of one, and a
permission taken back before and during the copy. What the person is told, and what is in the folder afterwards.

  python3 share_awkward.py    Emulator only: it wipes the app and the test folder. AwkwardFilesProvider is the other app.
"""
import re
import sys

import libhunt as h
import libmess as m
import jbout as j

F, check, say, shot = h.F, h.check, h.say, h.shot


def share(*which):
    m.shut()
    j.adb("shell", "am start -n %s/com.fadcam.ui.RoomDoorActivity -e room share-awkward --es files %s" % (j.PKG, ",".join(which)))


def result(sec=90):
    return h.sees(r"[Ss]aved in|Couldn't save|large file", sec) or h.words()


def walk():
    m.start("awkward")
    m.make()
    before = h.files(F)

    share("noname", "empty", "wrongtype", "justafile", "twice1", "twice2", "short", "refused", "midway")
    w = result()
    shot("nine awkward files")
    say("INFO", "nine: says " + w[:1200])
    new = {k.rsplit("/", 1)[-1]: v for k, v in h.files(F).items() if k not in before}
    say("INFO", "nine: in the folder %s" % new)
    check(new.get("Holiday.mp4") == 200000, "a film called a picture came in as a film")
    check(new.get("Dr. Smith talk.mp4") == 200000, "a film sent as 'a file' came in as a film")
    check(len([k for k in new if re.match(r"(From|Shared) .*\.mp4$", k)]) == 1, "the film with no name has a readable one and opens")
    check([k for k in new if k.startswith("Twice")] == ["Twice.jpg"], "the same picture twice is there once")
    check(len(new) == 4, "nothing empty, half or refused is in the folder (%d files)" % len(new))
    for name in ("Empty film.mp4", "Half film.mp4", "Refused film.mp4", "Taken back film.mp4"):
        check(name in w, "it names " + name)
    check("5 of 9" in w, "it says five of nine")
    for why in ("empty", "part of it", "didn't let Joy Creator read it", "stopped part way"):
        check(why in w, "each has its own reason: " + why)
    left = h.sh("find '%s' -name '*.joytmp' -o -name '*.tmp' | wc -l" % F).strip()
    check(left == "0", "no half-written file is left (%s)" % left)
    check(h.find("Done") is not None, "the buttons are on the screen")
    m.alive("nine awkward files")

    for one, words in (("empty", "empty"), ("short", "part of it"), ("refused", "didn't let Joy Creator read it"), ("midway", "stopped part way")):
        share(one)
        w = h.sees(r"Couldn't save", 60) or h.words()   # the last share's card can show for a moment first
        say("INFO", "%s alone: says %s" % (one, w[:300]))
        check("Couldn't save" in w and words in w, "%s on its own is said plainly" % one)
        check(not re.search(r"content://|Exception|\bE[A-Z]{3,}\b|Denial", w), "%s: no system words" % one)
    shot("one that broke off")

    share("huge")
    w = result(30)
    shot("three thousand GB")
    say("INFO", "huge: says " + w[:400])
    copy = h.find("Copy into my folder")
    check(copy is not None, "a very large film is asked about")
    if copy:
        h.tap_xy(copy.cx, copy.cy)
        w = h.sees(r"Couldn't save", 30) or h.words()
        say("INFO", "huge, copied: says " + w[:400])
        check("isn't room" in w, "and says there isn't room before anything is copied")

    share("big")
    seen = h.sees(r"so far", 40)
    say("INFO", "big: says " + (seen or "no progress")[:200])
    check(seen is not None, "a big film of no known size says how far it has got")
    w = result()
    check("Big film.mp4" in w and "aved in" in w, "and is saved")
    check(any(k.endswith("Big film.mp4") and v == 60 << 20 for k, v in h.files(F).items()), "whole")
    m.alive("awkward files one by one")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        walk()
    except SystemExit:
        raise
    except Exception as e:
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
