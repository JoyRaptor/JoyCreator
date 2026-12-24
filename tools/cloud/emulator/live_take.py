"""W1-P004: playing a puppet live over a film, in Studio, driven by a real touch screen.
  python3 live_take.py
A pin is dragged about while the film runs: the film starts by itself and stops on letting go; the keys follow the picture's
clock; the other pin keeps still. The same pin is then played again over the first take: nothing of the first may be left
under it, and one Undo brings the first back. Last, the app is left in the middle of a take: what was played is kept.
Project and helpers are stwide.py's."""
import json
import math
import re
import sys
import threading
import time

import jbfirst as f
import jbout as j
import stwide as s
from jbout import check, find, say, sh, shot


def keys_of():
    """The saved keys of the video over the film: [(ms, values)]."""
    time.sleep(6)               # it saves itself a moment after the change
    raw = sh("run-as %s cat files/faditor/projects/%s/project.json" % (j.PKG, s.PID))
    found = []

    def walk(o):
        if isinstance(o, dict):
            if "k" in o and "tp" in o and "h" in o:
                found.append(o)
            for v in o.values():
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    walk(json.loads(raw))
    return [(k["t"], k["h"]) for k in found[0].get("keys", [])] if found else []


def at(keys, t):
    """The pose at a time, straight between keys."""
    if t <= keys[0][0]:
        return keys[0][1]
    for (a, va), (b, vb) in zip(keys, keys[1:]):
        if a <= t <= b:
            q = (t - a) / float(max(1, b - a))
            return [x + (y - x) * q for x, y in zip(va, vb)]
    return keys[-1][1]


def sweep(p, across, frames=45):
    """The pin at p swung about, across or up and down, and let go. Returns the seconds it took (about 80 ms a frame on the
    cloud: the drag must end well before the 8 s film does)."""
    out = []
    for i in range(frames):
        d = 27 * j.DENSITY * math.sin(i / 6.)
        out.append({0: (p[0] + (d if across else 0), p[1] + (0 if across else d), .6)})
    t = time.time()
    s.play(out)
    return time.time() - t


def playing():
    n = s.by_id("btn_play_pause", s.ui())
    return bool(n) and "pause" in n.text


def takes():
    return [(int(a), int(b)) for a, b in re.findall(r"Puppet take (\d+)\.\.(\d+)ms", sh("logcat -d"))]


def closing(lifted):
    """Seconds from the finger lifting to the take's end in the app, and the stalls the app told of on the way."""
    log = sh("logcat -d -v epoch")
    ends = [float(m) for m in re.findall(r"^\s*(\d+\.\d+).*Puppet take", log, re.M)]
    slow = [(round(float(t) - lifted, 2), int(n)) for t, n in re.findall(r"^\s*(\d+\.\d+).*Skipped (\d+) frames", log, re.M)]
    say("INFO", "stalls (seconds from the finger lifting, frames): %s" % slow)
    return ends[-1] - lifted if ends else 99


def ways(keys, lo, hi):
    """How far each number of the pose travels between two times."""
    poses = [at(keys, t) for t in range(lo, hi + 1, 33)]
    return [max(p[i] for p in poses) - min(p[i] for p in poses) for i in range(len(poses[0]))]


def rounded(v):
    return [round(x, 3) for x in v]


def run():
    s.seed()
    check(f.fingers_ready(), "the touch screen can be driven")
    if not check(s.open_editor(0), "the editor opens"):
        return
    j.DENSITY = int(re.findall(r"(\d+)", sh("wm density"))[-1]) / 160.
    if not s.puppet_tab(0):
        return
    n = find("Pin controls")
    if not check(bool(n), "Puppet's buttons are on the screen"):
        return
    b, dp = n.b, j.DENSITY
    one, two = s.on_picture(.42, .54), s.on_picture(.6, .56)
    for to in (one, two):
        s.drag(b[0] + 29 * dp, b[1] + 29 * dp, *to, ms=900)
        time.sleep(1.5)
    shot("two_pins")
    check(len(s.pins()) == 2, "two pins: %s" % s.pins())

    # the first take
    sh("logcat -c")
    took = sweep(one, True)
    lifted = float(sh("date +%s.%3N").strip())
    time.sleep(1)
    still = not playing()
    shot("after_take_one")
    first, said = keys_of(), takes()
    late = closing(lifted)
    check(still and late < 1.5, "letting go ends the take and stops the film it started (%.2f s after)" % late)
    say("INFO", "a drag of %.1f s; takes %s; %d keys at %s" % (took, said, len(first), [k[0] for k in first]))
    if not check(len(said) == 1 and said[0][1] - said[0][0] > 500 and len(first) > 3, "playing the pin live makes one take with keys"):
        return
    check(said[0][1] - said[0][0] < took * 1000 + 300, "the take is no longer than the finger was down, over a cut in the film too")
    check(all(a[0] < c[0] for a, c in zip(first, first[1:])), "the keys go forward in time")
    lo, hi = said[0]
    w = ways(first, lo, hi)
    say("INFO", "each number's travel in take one: %s" % rounded(w))
    x = max(range(len(w)), key=lambda i: w[i])
    check(w[x] > .02, "the pin moves as it was played")
    check(all(v < w[x] * .1 for i, v in enumerate(w) if i != x), "nothing else moves: not the other pin, nor this one up and down")

    # again over it, from the start, the other way
    s.open_editor(0)
    if not s.puppet_tab(0):
        return
    time.sleep(3)
    shot("before_take_two")
    sh("logcat -c")
    sweep(one, False, 25)
    time.sleep(1)
    shot("after_take_two")
    second, said = keys_of(), takes()
    say("INFO", "second take %s; %d keys at %s" % (said, len(second), [k[0] for k in second]))
    if not check(len(said) == 1 and bool(second) and second != first, "playing it again over the first makes a second take"):
        return
    a, z = said[0]
    old, now = ways(first, a, z), ways(second, a, z)
    say("INFO", "between %d and %d ms: travel before %s, now %s" % (a, z, rounded(old), rounded(now)))
    check(old[x] > .02 and now[x] < old[x] * .15, "nothing of the first take is left under the second")
    check(max(v for i, v in enumerate(now) if i != x) > .02, "the second take is there")
    after = list(range(z + 400, hi, 100))
    if after:
        check(max(abs(at(first, t)[x] - at(second, t)[x]) for t in after) < .02, "after the second take the first goes on as it was")
    n = s.by_id("btn_undo", s.ui())
    if n:
        s.touch(n.cx, n.cy)
    check(keys_of() == first, "one Undo brings the first take back whole")

    # left in the middle of a take
    s.open_editor(0)
    if not s.puppet_tab(0):
        return
    sh("logcat -c")
    t = threading.Thread(target=sweep, args=(one, False, 90))
    t.start()
    time.sleep(3)
    sh("input keyevent KEYCODE_HOME")
    t.join()
    third = keys_of()
    say("INFO", "left in the middle: takes %s, %d keys" % (takes(), len(third)))
    check(bool(third) and third != first, "leaving in the middle of a take keeps what was played")
    check(s.open_editor(0), "and the project opens again")
    shot("opened_again")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    run()
    j.finish()
