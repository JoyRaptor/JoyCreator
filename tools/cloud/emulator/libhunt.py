"""The Library under hard use, second round (LIB-HUNT, 12-24): 2,000 files to Trash and back in one go, ten files shared in at once with
one that can't be read, a share closed or stopped half way, and Put back when the folder has gone or the name is taken.

  python3 libhunt.py <walk>   walks at the bottom. Emulator only: it wipes the app and the test folder.
"""
import os
import re
import sys
import time

import libmess as m
import jbout as j

F = m.F
sh, say, check, shot, find, tap_xy = m.sh, m.say, m.check, m.shot, m.find, m.tap_xy
S = "/sdcard/Download/hunt"
LONG = "long " + "\u00e9" * 90 + ".jpg"
ODD = [LONG, "Dino  walk.jpg", "\U0001F469\u200d\U0001F467 party \U0001F389.jpg", "x" * 150 + ".jpg"]


def words():
    return " / ".join(x.text for x in m.ui() if x.text)


def sees(pattern, sec):
    """Waits for words on the screen; the whole screen's words when they come, else None."""
    end = time.time() + sec
    while time.time() < end:
        w = words()
        if re.search(pattern, w):
            return w
        time.sleep(1)
    return None


def files(where, all_=False):
    """name -> size, of every file below a folder of the phone."""
    x = sh("find '%s' -type f%s -exec stat -c '%%s %%n' {} +" % (where, "" if all_ else " -not -path '*/.*/*'"), 120)
    return {l.split(" ", 1)[1].replace(where + "/", "", 1): int(l.split(" ", 1)[0]) for l in x.splitlines() if " " in l and l.split(" ", 1)[0].isdigit()}


def photo(path, i):
    """A picture of its own: the same photo with a tail of its own length, so its size says which one it is."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, "wb").write(open(m.TMP + "/photo.jpg", "rb").read() + b"%06d" % i + b"." * i)


def batch_trash():
    j.tap("Choose several", wait=2)
    j.tap("Select all", wait=3)
    shot("all chosen")
    sh("logcat -c")
    j.tap("Trash", exact=True, wait=1.5)
    if find("Tap again"):
        j.tap("Tap again", wait=0)


def walk_bulk():
    """2,000 photos to Trash in one choice, and Undo: quick, and every one is there under its own name."""
    m.start("bulk")
    m.make()
    j.adb("push", m.TMP + "/photo.jpg", F + "/Many/p 1.jpg")
    sh("cd %s/Many && for i in $(seq 2 2000); do cp 'p 1.jpg' \"p $i.jpg\"; done" % F, 300)
    n, _ = m.door("p ", wait=60)
    for _ in range(20):
        if n and n >= 2000:
            break
        time.sleep(3)
        l = [x for x in sh("logcat -d -s LibraryDoor").splitlines() if "shown " in x]
        n = int(re.search(r"shown (\d+)", l[-1]).group(1)) if l else n
    say("INFO", "bulk: the Library shows %s" % n)
    batch_trash()
    t0 = time.time()
    took, last = None, -1
    while time.time() - t0 < 600:
        left = int(sh("ls %s/Many | wc -l" % F).strip() or 0)
        if left == 0:
            took = time.time() - t0
            break
        if time.time() - t0 > 60 and int((time.time() - t0) / 60) != last:
            last = int((time.time() - t0) / 60)
            say("INFO", "bulk: %d s, %d left" % (time.time() - t0, left))
        time.sleep(2)
    say("INFO", "bulk: " + sh("logcat -d | grep 'trash timing' | tail -2").strip())
    check(took is not None and took < 180, "bulk: 2,000 photos are in Trash within three minutes (%s)" % ("%.0f s" % took if took else "%d left after 10 minutes" % left))
    if took is None:
        return
    end = time.time() + 40
    undo = None
    while time.time() < end and not undo:
        undo = find("Undo")
    shot("2,000 in Trash")
    say("INFO", "bulk: says " + words()[:300])
    if not check(bool(undo), "bulk: Undo is offered"):
        return
    tap_xy(undo.cx, undo.cy)
    t0 = time.time()
    took = None
    while time.time() - t0 < 600:
        if int(sh("ls %s/Many | wc -l" % F).strip() or 0) >= 2000:
            took = time.time() - t0
            break
        time.sleep(2)
    check(took is not None and took < 180, "bulk: Undo brings all 2,000 back within three minutes (%s)" % ("%.0f s" % took if took else "not in 10 minutes"))
    time.sleep(5)
    say("INFO", "bulk, after Undo: says " + words()[:300])
    shot("2,000 back")
    have = {x for x in sh("ls %s/Many" % F).splitlines()}
    check(have == {"p %d.jpg" % i for i in range(1, 2001)}, "bulk: every one has its own name again (%d)" % len(have))
    m.alive("2,000 to Trash and back")


def share(count, missing=None):
    m.shut()
    j.adb("shell", "am start -n %s/com.fadcam.ui.RoomDoorActivity -e room share-many --es from '%s' --ei count %d%s" % (
        j.PKG, S, count, " --es missing '%s'" % missing if missing else ""))


def push(local):
    sh("rm -rf %s; mkdir -p %s" % (S, S))
    j.adb("push", local + "/.", S + "/", timeout=300)
    sh("chmod -R a+rwX " + S)
    for p in ("READ", "WRITE"):     # the walk's start took the leave to read other folders away
        sh("pm grant %s android.permission.%s_EXTERNAL_STORAGE" % (j.PKG, p))


def walk_ten():
    """Ten files at once: three of one name, odd and long names, the same photo twice, and one that can't be read in the middle."""
    m.start("ten")
    m.make()
    names = ["Beach.jpg", "Beach.jpg", "beach.jpg", LONG, "\U0001F469\u200d\U0001F467 party \U0001F389.jpg", "Dino  walk.jpg", "image.jpg", "image.jpg", "last.jpg"]
    for i, n in enumerate(names):
        photo("/tmp/ten/%02d/%s" % (i, n), i + 1)
    push("/tmp/ten")
    sh("mkdir -p %s; echo mine > %s/Beach.jpg" % (F, F))
    before = files(F)
    share(10, "Gone from the app.jpg")
    w = sees(r"[Ss]aved in|Couldn't save", 90) or words()
    shot("ten shared")
    say("INFO", "ten: says " + w[:900])
    now = files(F)
    new = {k: v for k, v in now.items() if k not in before}
    base = os.path.getsize(m.TMP + "/photo.jpg") + 6
    got = sorted(v - base for v in new.values())
    check(got == list(range(1, 10)), "ten: all nine that can be read are in the folder, once each (%s: %s)" % (got, sorted(new)))
    check("Gone from the app.jpg" in w and "9 of 10" in w, "ten: it says nine of ten, and names the one that is not")
    check(sh("cat %s/Beach.jpg" % F).strip() == "mine", "ten: the Beach that was there is untouched")
    check(find("Done") is not None, "ten: the buttons are on the screen")
    m.alive("ten at once")
    # all ten again: nothing is made twice
    share(10, "Gone from the app.jpg")
    w = sees(r"[Ss]aved in|Couldn't save", 90) or words()
    shot("ten shared again")
    check(len(files(F)) == len(now), "ten: shared again, nothing is there twice (%d)" % len(files(F)))
    say("INFO", "ten, again: says " + w[:500])


def walk_stop():
    """A share of 200 that somebody tries to close, and one that is stopped: what came in is said, and it is what is there."""
    m.start("stop")
    m.make()
    for i in range(200):
        photo("/tmp/stop/IMG_%04d.jpg" % i, i + 1)
    push("/tmp/stop")
    share(200)
    for _ in range(30):
        if len(files(F)) >= 5:
            break
        time.sleep(.5)
    tap_xy(540, 250)
    time.sleep(1.5)
    shot("tapped beside the card")
    check("ShareIn" in m.front(), "stop: a tap beside the card does not close it while files come in (%s)" % m.front())
    n = find("Stop here")
    if check(bool(n), "stop: Stop here is offered"):
        tap_xy(n.cx, n.cy)
    w = sees(r"[Ss]aved in", 60) or words()
    shot("stopped")
    say("INFO", "stop: says " + w[:600])
    g = re.search(r"(\d+) of 200 saved", w)
    time.sleep(2)
    have = len(files(F))
    check(bool(g) and int(g.group(1)) == have, "stop: it says how many came in, and that many are there (%s, %d)" % (g and g.group(1), have))
    check("you stopped it" in w, "stop: and why the others did not")
    half = [x for x in files(F, True) if x.endswith(".joytmp")]
    check(not half, "stop: no half file is left (%s)" % half)
    # shared again: only the rest comes in
    share(200)
    sees(r"[Ss]aved in", 240)
    check(len(files(F)) == 200, "stop: shared again, all 200 are there, once each (%d)" % len(files(F)))
    shot("all of them")
    m.alive("stopping a share")


def trash_screen():
    m.shut()
    j.adb("shell", "am start -n %s/com.fadcam.MainActivity --es open_overlay trash" % j.PKG)
    time.sleep(9)


def put_back(name):
    """On the Trash screen: that item, Restore. What it says."""
    for _ in range(4):
        n = find(name)
        if n:
            break
        m.swipe(540, 1600, 540, 800, 300)
        time.sleep(1)
    if not n:
        say("INFO", "Trash does not show '%s': %s" % (name, words()[:300]))
        return ""
    tap_xy(n.cx, n.cy)
    time.sleep(2)
    for w in ("Put back", "Restore"):
        b = find(w)
        if b:
            tap_xy(b.cx, b.cy)
            break
    w = m.listen(7)
    return " | ".join(x for x in w.split(" | ") if re.search("estored|back|reach", x)) or w[:300]


def walk_back():
    """Put back: the folder has gone, the name is taken, something else has the folder's name; and odd names stay letter for letter."""
    m.start("back")
    m.make()
    for i, n in enumerate(ODD + ["taken.jpg", "blocked.jpg"]):
        photo("/tmp/back/%s/%s" % ("Block" if n == "blocked.jpg" else "Trip/Day 1", n), i + 1)
    j.adb("push", "/tmp/back/.", F + "/", timeout=120)
    was = files(F)
    n, _ = m.door("")
    say("INFO", "back: the Library shows %s of %d" % (n, len(was)))
    sh("rm -rf %s/.joycreator/Trash/*" % F)   # what an earlier walk left there
    batch_trash()
    time.sleep(12)
    shot("all in Trash")
    left = files(F)
    check(not left, "back: all are in Trash (%s)" % sorted(left))
    sh("rm -rf '%s/Trip' '%s/Block'; mkdir -p '%s/Trip/Day 1'; echo newer > '%s/Trip/Day 1/taken.jpg'; echo a file > '%s/Block'" % (F, F, F, F, F))
    trash_screen()
    shot("the Trash")
    w = put_back("taken")
    shot("put back, name taken")
    say("INFO", "back, taken: " + w[:300])
    check("taken 2" in w, "back: it says the new name of the one whose name was taken")
    w = put_back("blocked")
    shot("put back, folder impossible")
    say("INFO", "back, blocked: " + w[:300])
    check("at the top" in w, "back: it says where the one without its folder went")
    sh("rm -rf '%s/Trip/Day 1/taken.jpg'; mv '%s/Trip/Day 1/taken 2.jpg' %s/kept.jpg; rm -rf %s/Trip" % (F, F, F, F))
    for part in ("long", "Dino", "party", "xxxx"):
        w = put_back(part)
        say("INFO", "back, %s: %s" % (part, w[:200]))
    shot("the Trash after")
    now = files(F)
    for i, n in enumerate(ODD):
        check(now.get("Trip/Day 1/" + n) == was.get("Trip/Day 1/" + n), "back: letter for letter, in its folder made again: %s" % n[:24])
    check(now.get("blocked.jpg") == was["Block/blocked.jpg"] and sh("cat %s/Block" % F).strip() == "a file", "back: the blocked one is at the top, the other file untouched")
    say("INFO", "back: the folder holds %s" % sorted(now))
    m.alive("putting back")


def walk_names():
    """Rename and Move with a name that is taken, a name of signs only, a very long one and emoji: said plainly, Undo is letter for letter."""
    m.start("names")
    m.make()
    for i, n in enumerate(["one.jpg", "Fox.jpg", "Dino  walk.jpg"]):
        photo("/tmp/names/Clips/" + n, i + 1)
    j.adb("push", "/tmp/names/.", F + "/", timeout=120)

    def rename(q, to):
        m.shut()
        m.door(q, sheet=True)
        m.row("Rename")
        time.sleep(2)
        sh("input keycombination 113 29 2>/dev/null; input keyevent 123; for i in $(seq 1 40); do echo 67; done | xargs input keyevent")
        sh("input text '%s'; input keyevent 66" % to.replace(" ", "%s"))
        return m.listen(6)

    w = rename("one", "Fox")
    say("INFO", "names, taken: " + w[:300])
    e = files(F)
    say("INFO", "names: " + str(sorted(e)))
    check("Fox 2" in w and len(e) == 3, "names: renamed to a taken name, it says the name it got")
    shot("renamed to a taken name")
    w = rename("Dino", "Dino")
    n = find("Undo")
    if check(bool(n), "names: Undo is offered after a rename"):
        tap_xy(n.cx, n.cy)
        time.sleep(5)
    e = files(F)
    check("Clips/Dino  walk.jpg" in e, "names: Undo gives the old name back letter for letter (%s)" % sorted(e))
    w = rename("Dino", "?")
    say("INFO", "names, signs: " + w[:200])
    e = files(F)
    check(len(e) == 3 and all(x.endswith(".jpg") for x in e), "names: a name of signs only keeps the photo a photo (%s)" % sorted(e))
    m.alive("odd names")


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        for name in sys.argv[1:]:
            WALKS[name]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
