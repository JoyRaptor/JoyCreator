"""LOB-DEMO: a room with nothing of the person's own plays its demo clip; without a clip, today's box; their work wins.

The clips are only for this walk (assets/lobby_demos), put where a debug build looks first (HeroDemoFiles); none is in the app.
"""
import os
import re
import sys
import time

import lobfirst as l
import jbout as j
from jbfirst import Person, fresh, to_lobby
from jbout import check, find, say, sh, shot, tap_xy

HERE = os.path.dirname(os.path.abspath(__file__)) + "/assets/lobby_demos/"
THERE = "/sdcard/Android/data/%s/files/lobby_demos" % j.PKG
BOX = (60, 420, 1020, 900)      # inside the hero, upright


def log():
    return sh("logcat -d -s LobbyDemo:* HeroClip:* HeroDemo:*")


def clear():
    sh("logcat -c")


def put(name, source=None):
    sh("mkdir -p " + THERE)
    j.adb("push", source or HERE + name, "%s/%s" % (THERE, name))


def room(name, wait=4):
    """To the room whose big name should stand at the left. The front one is never tapped: that opens it."""
    n = l.lobby()
    for _ in range(10):
        row = [m for m in n if m.click and m.text and m.b[3] < 360 and m.b[1] > 200]
        if any(m.text.upper() == name and 0 <= m.b[0] < 60 for m in row):
            time.sleep(wait)
            check(True, "demo: in front: " + name)
            return
        ahead = [m for m in row if m.b[0] > 200]
        if not ahead:
            break
        m = next((m for m in ahead if m.text.upper() == name and m.b[0] < 940), min(ahead, key=lambda m: m.b[0]))
        tap_xy(m.b[0] + 90, m.cy)
        time.sleep(2.5)
        n = l.ui()
    check(False, "demo: %s comes to the front" % name)
    shot("not in front " + name)


def moving(what, want=True):
    a = j.pixels()
    time.sleep(1.2)
    c = 100 * j.changed(a, j.pixels(), BOX)
    check((c > 1) == want, "demo: %s: the box %s (%.1f %% changed)" % (what, "moves" if want else "is still", c))


def said(word, what, want=True):
    check((word in log()) == want, "demo: %s ('%s' %s in the log)" % (what, word, "is" if want else "is not"))


def walk_none():
    """No clip at all: every room as it was before this was built."""
    p = Person("demo")
    fresh()
    sh("settings put global animator_duration_scale 1")
    to_lobby(p)
    time.sleep(6)
    clear()
    for name in ("STUDIO", "CAPTURE", "JOYBRUSH", "AVATAR"):
        room(name)
        shot("none " + name)
    said(".mp4", "without clips nothing is played", False)


def walk_play():
    """Clips for three rooms, on the same lobby: they play, loop without a stop, and rest when they should."""
    for r in ("studio.mp4", "capture.mp4", "joybrush.mp4"):
        put(r)
    clear()
    l.restart()
    time.sleep(6)
    for name in ("STUDIO", "CAPTURE", "JOYBRUSH"):
        room(name, 5)
        shot("plays " + name)
        moving(name)
        said("plays %s.mp4" % name.lower(), name + " plays its own clip")
    room("AVATAR")
    shot("no clip for AVATAR")
    moving("AVATAR, which has no clip", False)
    room("JOYBRUSH")
    clear()
    time.sleep(16)
    print("   ", "\n    ".join(re.findall(r"loop gap.*", log())))
    gaps = [int(x) for x in re.findall(r"loop gap (-?\d+) ms", log())]
    check(len(gaps) >= 2, "demo: it goes round (%s)" % gaps)
    # a phone shows each picture for 33 ms; the emulator draws in software and is slower, so this only catches a stop
    check(gaps and max(gaps) < 250, "demo: no stop where it goes round (%s ms)" % gaps)
    said("plays", "the going round never starts it over", False)

    clear()
    j.tap("Open the library", l.ui(), wait=4)
    said("clip put away", "under the Library it stops")
    j.back()
    time.sleep(4)
    moving("back from the Library")
    clear()
    sh("input keyevent HOME")
    time.sleep(3)
    said("clip put away", "with the app away it stops")
    sh(l.MAIN)
    time.sleep(5)
    moving("back in the app")

    clear()
    sh("dumpsys battery unplug; cmd power set-mode 1")
    time.sleep(4)
    said("rests", "battery saver switched on while it plays")
    moving("battery saver on", False)
    shot("battery saver")
    clear()
    sh("cmd power set-mode 0; dumpsys battery reset")
    time.sleep(4)
    said("plays", "battery saver off again")
    moving("battery saver off")

    sh("settings put global animator_duration_scale 0")
    l.restart()
    time.sleep(5)
    room("JOYBRUSH")
    moving("animations off", False)
    shot("animations off")
    sh("settings put global animator_duration_scale 1")

    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
    time.sleep(8)
    shot("sideways")
    sh("settings put system user_rotation 0")
    time.sleep(6)


def walk_carried():
    """For a build that carries a studio.mp4 of its own (none does until the owner's clips are in)."""
    p = Person("demo")
    fresh()
    sh("settings put global animator_duration_scale 1")
    to_lobby(p)
    time.sleep(6)
    room("STUDIO", 5)
    shot("the app's own clip")
    moving("the app's own clip")
    said("plays studio.mp4", "it plays from inside the app")


def walk_own():
    """A broken clip leaves today's box; the first drawing takes the demo's place for good."""
    open("/tmp/bad.mp4", "w").write("not a film")
    put("avatar.mp4", "/tmp/bad.mp4")
    l.restart()
    time.sleep(6)
    room("AVATAR")
    shot("a broken clip")
    moving("a broken clip", False)
    check(j.PKG in j.front(), "demo: a broken clip does no harm")
    room("JOYBRUSH", 5)
    moving("before the first drawing")
    p = Person("demo")
    l.goal(p, "a drawing", "Start a new drawing", wait=8)
    if check(j.in_jb(), "demo: JoyBrush opens"):
        j.stroke(.2, .4, .8, .6)
        time.sleep(2)
        j.back()
        time.sleep(6)
    clear()
    room("JOYBRUSH", 6)
    n = l.look("their own drawing")
    check(bool(find("Drawing 1", n)), "demo: their drawing is in the box")
    said("joybrush.mp4", "the demo is gone", False)
    box = find("JoyBrush, ", [m for m in n if m.b[3] - m.b[1] > 400 and m.b[2] - m.b[0] > 1000]) or \
        next((m for m in n if m.click and m.b[2] - m.b[0] > 1000 and 400 < m.b[3] - m.b[1] < 1200), None)
    time.sleep(6)               # the picture drifts, slowly growing
    w, h, px = j.pixels()
    for y, where in ((box.b[1] - 6, "above"), (box.b[3] + 6, "below")) if box else ():
        o = (y * w + w // 2) * 4
        check(sum(px[o:o + 3]) < 120, "demo: the drifting picture stays in its box, %s (%s)" % (where, tuple(px[o:o + 3])))
    check(bool(box), "demo: the box is found")
    clear()
    l.restart()
    time.sleep(6)
    room("JOYBRUSH", 5)
    shot("their own after a restart")
    said("joybrush.mp4", "no flash of the demo before it", False)
    j.crashes("the lobby demos")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        for w in sys.argv[1:]:
            globals()["walk_" + w]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
