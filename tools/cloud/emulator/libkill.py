"""The app closed in the middle of a rename, a move and a share-in (LIB-KILL, 12-24): at the next start nothing is lost, everything
that used the file still finds it, no half file is left, and the person is told how many shared files came in.

  python3 libkill.py <walk>   walks at the bottom. Emulator only: it wipes the app and the test folder.
"""
import json
import os
import sys
import time

import libhunt as h
import libmess as m
import jbout as j

F, sh, say, check, shot, find, tap_xy = m.F, m.sh, m.say, m.check, m.shot, m.find, m.tap_xy
LOOKS = 150
MAIN = "am start -W -n %s/com.fadcam.MainActivity" % j.PKG


def kill_when(test, press=""):
    """On the phone itself, so nothing is waited for: closes the app the moment the test holds. False when it never did."""
    return "closed" in sh((press + " & " if press else "") + "i=0; while ! %s && [ $i -lt 3000 ]; do i=$((i+1)); sleep 0.02; done; %s && am force-stop %s && echo closed" % (test, test, j.PKG), 200)


def used_by():
    """The place each look has for its picture."""
    out = {}
    for l in sh("cd %s/Supplies/Looks && grep -o '\"photo\": *\"[^\"]*\"' *.text.json" % F, 60).splitlines():
        if '"photo"' in l:       # (a look being written this moment is not there: grep says so)
            n, rest = l.split(":", 1)
            out[n] = json.loads("{" + rest + "}")["photo"]
    return out


def looks():
    """One picture and many TextLab looks that use it: pointing them all at a new name takes a while."""
    m.make()
    os.makedirs("/tmp/kill/Supplies/Looks", exist_ok=True)
    os.makedirs("/tmp/kill/Clips", exist_ok=True)
    h.photo("/tmp/kill/Clips/Pic.jpg", 1)
    h.photo("/tmp/kill/Other/Pic twin.jpg", 1)
    for i in range(LOOKS):
        json.dump({"format": "joy.text", "name": "Look %d" % i, "text": "Hello", "photo": "Clips/Pic.jpg"},
                  open("/tmp/kill/Supplies/Looks/Look %03d.text.json" % i, "w"), indent=2)
    j.adb("push", "/tmp/kill/.", F + "/", timeout=200)
    n, _ = m.door("Look", wait=20)
    say("INFO", "looks seen by the Library: %s" % n)
    time.sleep(5)


def after(what, new):
    """The app starts again: do all the looks find the picture?"""
    now = used_by()
    left = sum(1 for v in now.values() if v == "Clips/Pic.jpg")
    say("INFO", "%s: closed with %d of %d looks still at the old name" % (what, left, len(now)))
    check(left > 0, "%s: the app was closed before the job was done (else this proves nothing)" % what)
    sh("logcat -c")
    sh(MAIN)
    for _ in range(40):
        time.sleep(2)
        now = used_by()
        if len(now) == LOOKS and all(v == new for v in now.values()):
            break
    shot(what + " after the next start")
    say("INFO", "%s: %s" % (what, sh("logcat -d | grep -E 'LIB-KILL|LIB-m3' | tail -3").strip()))
    wrong = {v for v in now.values() if v != new}
    check(len(now) == LOOKS and not wrong, "%s: at the next start all %d looks find the picture (%d do; others at %s)" % (
        what, LOOKS, sum(1 for v in now.values() if v == new), sorted(wrong)))
    e = sorted(x for x in h.files(F, True) if ("Pic" in x or "Fox" in x) and "Versions" not in x)
    check(e == sorted([new, "Other/Pic twin.jpg"]), "%s: the picture is there once, its twin untouched (%s)" % (what, e))
    bad = [x for x in h.files(F, True) if x.endswith((".joytmp", ".joyold"))]
    check(not bad, "%s: no half file is left (%s)" % (what, bad))
    m.alive(what)


def walk_rename():
    m.start("killed rename")
    looks()
    m.shut()
    m.door("Pic", sheet=True)
    n = find("Pic twin")
    if n and not find("Clips"):
        say("INFO", "the sheet: " + h.words()[:200])
    m.row("Rename")
    time.sleep(2)
    shot("the name field")
    sh("input keyevent 123; for i in $(seq 1 6); do echo 67; done | xargs input keyevent")
    shot("the name rubbed out")
    sh("input text Fox")
    time.sleep(1)
    shot("about to rename")
    n = find("Rename", None, True)
    check(bool(n) and n.b[3] < 1575, "rename: the field and its button stay above the keyboard while typing (button %s)" % (n.b if n else None,))
    ok = kill_when("[ -f %s/Clips/Fox.jpg ]" % F, "input keyevent 66")     # one shell: a press left behind in its own dies with it
    if not check(ok, "rename: the file got its new name and the app was closed that moment"):
        say("INFO", "folder: %s; says %s" % (sorted(x for x in h.files(F) if "ook" not in x), h.words()[:300]))
        return
    after("rename", "Clips/Fox.jpg")


def walk_field():
    """Rename opened twelve times: the name has to be seen while it is typed, however the keyboard and the sheet race each other."""
    m.start("the name field")
    looks()             # the app is busy with them while the sheet and the keyboard move: that is when it was hidden
    hidden = []
    for i in range(12):
        m.shut()
        m.door("Pic", sheet=True)
        m.row("Rename")
        time.sleep((0, .5, 1, 2)[i % 4])
        sh("input keyevent 123; for i in $(seq 1 %d); do echo 67; done | xargs input keyevent; input text Fox" % (30 if i % 2 else 6))
        time.sleep(1.5)
        n = find("Rename", None, True)
        if not n or n.b[3] >= 1575:
            hidden.append((i + 1, n.b if n else None))
            shot("hidden %d" % (i + 1))
    shot("the last one")
    check(not hidden, "field: seen above the keyboard all twelve times (hidden: %s)" % hidden)


def walk_move():
    m.start("killed move")
    looks()
    sh("mkdir -p %s/Trip; echo x > %s/Trip/there.txt" % (F, F))
    m.shut()
    m.door("Pic", sheet=True)
    m.row("=Move")
    time.sleep(4)
    shot("folders to move to")
    n = find("Trip")
    if not check(bool(n), "move: the folder is offered"):
        return
    ok = kill_when("[ -f %s/Trip/Pic.jpg ]" % F, "input tap %d %d" % (n.cx, n.cy))
    if not check(ok, "move: the file was in its new folder and the app was closed that moment"):
        say("INFO", "folder: %s; says %s" % (sorted(x for x in h.files(F) if "ook" not in x), h.words()[:300]))
        return
    after("move", "Trip/Pic.jpg")


def walk_share():
    """30 pictures of 15 MB: the app is closed after a few. What came in stays, the rest is asked for again, and nothing twice."""
    m.start("killed share")
    m.make()
    os.makedirs("/tmp/killshare", exist_ok=True)
    base = open(m.TMP + "/photo.jpg", "rb").read()
    for i in range(30):
        open("/tmp/killshare/Holiday %02d.jpg" % (i + 1), "wb").write(base + bytes([i + 1]) * (15 * 1024 * 1024 + i))
    h.push("/tmp/killshare")
    h.share(30)
    ok = kill_when("[ $(ls %s | grep -c Holiday) -ge 7 ]" % F)
    check(ok, "share: the app was closed with a few of 30 in")
    time.sleep(2)
    e = h.files(F, True)
    whole = [x for x in e if x.endswith(".jpg")]
    say("INFO", "share: closed with %d whole, half: %s" % (len(whole), [x for x in e if x.endswith(".joytmp")]))
    sizes = {len(base) + 15 * 1024 * 1024 + i for i in range(30)}
    check(all(e[x] in sizes for x in whole), "share: every picture that has its name is whole")
    sh("logcat -c")
    sh(MAIN)
    w = h.sees("closed", 25)
    shot("the next start says")
    say("INFO", "share: says " + str(w)[:700])
    check(bool(w) and "%d of 30" % len(whole) in w, "share: the next start says how many came in (%d of 30)" % len(whole))
    time.sleep(6)
    half = [x for x in h.files(F, True) if x.endswith(".joytmp")]
    check(not half, "share: no half file is left (%s)" % half)
    h.share(30)
    h.sees(r"[Ss]aved in|Couldn't save", 200)
    shot("shared again")
    e = h.files(F)
    check(sorted(e.values()) == sorted(sizes), "share: shared again, all 30 are there, once each (%d%s)" % (len(e), "" if len(e) == 30 else ": %s" % sorted(e.items())))
    m.shut()
    sh(MAIN)
    time.sleep(6)
    check("closed" not in h.words(), "share: and it is not said a second time")
    m.alive("a share cut short")


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    for name in sys.argv[1:]:
        try:
            WALKS[name]()
        except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
            import traceback
            traceback.print_exc()
            say("FAIL", "the walk itself stopped: %r" % e)
            shot("walk_stopped")
    j.finish()
