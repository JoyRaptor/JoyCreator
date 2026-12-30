"""The Library with a real person's mess in it: thousands of files, broken ones, odd names, files that go while it is open, a full
phone, a folder the app may no longer read, a card pulled out.

  python3 libmess.py <walk>   walks at the bottom. Emulator only: it wipes the app, fills the phone, takes permissions away.
"""
import os
import re
import subprocess
import sys
import time

import lobfirst as lf
from lobfirst import F, Person, fresh, library, lobby, on_top, slow_ui, to_lobby, ui        # noqa: F401
import jbout as j

sh, say, check, shot, find, tap_xy, swipe, back, front = j.sh, j.say, j.check, j.shot, j.find, j.tap_xy, j.swipe, j.back, j.front
j.counts.setdefault("TOUCHES", 0)
j.counts.setdefault("DOUBT", 0)
TMP = "/tmp/mess"

# name in the folder -> what it is
ODD = {
    "تسجيل العيد.mp4": "clip", "صورة ١٢٣.jpg": "photo", "👩‍👧 party 🎉.jpg": "photo", "Cafe\u0301 menu.jpg": "photo", "100% #1 & co.jpg": "photo",
    "it's (final) [v2]+.jpg": "photo", "  two spaces.jpg": "photo", "Zürich ñandú 赤ちゃん.jpg": "photo", "no ending": "photo",
    "empty.mp4": "nothing", "half a film.mp4": "half", "half a photo.jpg": "halfphoto", "empty photo.png": "nothing",
    "half a song.mp3": "halfsong", "words as film.mp4": "text", "half a project.joyproject": "halfproject", "empty project.joyproject": "nothing",
    "half a drawing.joybrush": "half", "empty drawing.joybrush": "nothing", "half a look.vis.json": "text", "half a title.text.json": "text",
    "half a sheet.sprite.json": "text", "half a person.avatar.json": "text", "half a character.character.json": "text",
    "half a pack.joypack": "half", "half a brush.brush.json": "text", "half a font.ttf": "text",
    "download.crdownload": "half", "old film.mkv": "half", "year 1970.jpg": "photo", "year 2037.jpg": "photo",
    "long " + "é" * 118 + ".jpg": "photo",
}


def run(*a):
    r = subprocess.run(a, capture_output=True)
    if r.returncode:
        print("COMMAND FAILED", a[:6], r.stderr.decode("utf-8", "replace")[-400:])


def make():
    """The files, once."""
    if os.path.isdir(TMP):
        return
    os.makedirs(TMP)
    if subprocess.run("command -v ffmpeg", shell=True, capture_output=True).returncode:
        subprocess.run("sudo apt-get install -y -q ffmpeg >/dev/null 2>&1", shell=True)
    ff = ["ffmpeg", "-loglevel", "error", "-y"]
    run(*ff, "-f", "lavfi", "-i", "testsrc2=size=320x180:rate=15:duration=4", "-f", "lavfi", "-i", "sine=duration=4", "-c:v", "libx264",
        "-preset", "veryfast", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", TMP + "/clip.mp4")
    run(*ff, "-f", "lavfi", "-i", "testsrc2=size=320x240:rate=1:duration=1", "-frames:v", "1", TMP + "/photo.jpg")
    run(*ff, "-f", "lavfi", "-i", "sine=duration=6", TMP + "/song.mp3")
    run(*ff, "-f", "lavfi", "-i", "color=c=navy:size=640x360:rate=2:duration=14430", "-f", "lavfi", "-i", "sine=duration=14430:sample_rate=16000",
        "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "24k", "-shortest", TMP + "/long.mp4")
    run(*ff, "-f", "lavfi", "-i", "sine=duration=14430:sample_rate=16000", "-c:a", "aac", "-b:a", "24k", TMP + "/long.m4a")
    clip, photo, song = (open(TMP + "/" + n, "rb").read() for n in ("clip.mp4", "photo.jpg", "song.mp3"))
    what = {"clip": clip, "photo": photo, "nothing": b"", "half": clip[:len(clip) // 3], "halfphoto": photo[:len(photo) // 3],
            "halfsong": song[:400], "text": b"{\"format\": \"joy", "halfproject": b"{\"schemaVersion\": 7, \"name\": \"Holiday\", \"timel"}
    os.makedirs(TMP + "/odd")
    for n, k in ODD.items():
        open(TMP + "/odd/" + n, "wb").write(what[k])


def put_mess():
    make()
    j.adb("push", TMP + "/odd/.", F + "/Odd/", timeout=120)
    sh("cd %s/Odd && touch -t 197001020000 'year 1970.jpg'; touch -t 203701010000 'year 2037.jpg'" % F)
    there = sh("ls %s/Odd | wc -l" % F).strip()
    say("INFO", "odd files: %d made, %s on the phone" % (len(ODD), there))


def paints():
    """Every paint of the Library since the log was cleared: (seconds of the day, cards, quick or full)."""
    out = []
    for l in sh("logcat -d | grep 'paint: '").splitlines():
        g = re.search(r"(\d\d):(\d\d):(\d\d\.\d+).*paint: (\d+) cards, (\w+)", l)
        if g:
            out.append((int(g.group(1)) * 3600 + int(g.group(2)) * 60 + float(g.group(3)), int(g.group(4)), g.group(5)))
    return out


def now():
    h, m, s = sh("date +%H:%M:%S.%N").strip().split(":")
    return int(h) * 3600 + int(m) * 60 + float(s)


def wait_full(most=90):
    t = time.time()
    while time.time() - t < most:
        p = [x for x in paints() if x[2] == "full"]
        if p:
            return p[-1]
        time.sleep(1)
    return None


def door(q, sheet=False, kind=None, wait=9):
    """The Library on a search for q. What it shows: (how many, their names)."""
    sh("logcat -c")
    j.adb("shell", "am start -n %s/com.fadcam.ui.RoomDoorActivity -e room library-new --ez all true -e q '%s'%s%s" % (
        j.PKG, q.replace("'", "'\\''"), " --ez sheet true" if sheet else "", " -e kind " + kind if kind else ""))
    t = time.time()
    while time.time() - t < wait + 25:
        time.sleep(1.5)
        l = [x for x in sh("logcat -d -s LibraryDoor").splitlines() if "shown " in x]
        if l:
            g = re.search(r"shown (\d+):(.*)", l[-1])
            if sheet:
                time.sleep(3)
            return int(g.group(1)), g.group(2)
    return None, ""


def row(words):
    """Taps a row of the open sheet."""
    exact = words[0] == "="
    words = words.strip("=")
    n = find(words, None, exact)
    if not n:
        for _ in range(3):
            swipe(540, 1700, 540, 900, 300)
            time.sleep(1.2)
            n = find(words, None, exact)
            if n:
                break
    if not n:
        say("INFO", "no row '%s'" % words)
        return False
    tap_xy(n.cx, n.cy)
    return True


def plain_ui():
    """The screen without writing a file on the phone, for when it has no room for one."""
    import xml.etree.ElementTree as ET
    x = j.adb("exec-out", "uiautomator", "dump", "/dev/tty", raw=True).split(b"</hierarchy>")[0] + b"</hierarchy>"
    try:
        root = ET.fromstring(x[x.index(b"<?xml"):])
    except (ET.ParseError, ValueError):
        return []
    out = []

    def walk(e, parents):
        for c in e.findall("node"):
            n = j.Node(c, parents)
            if parents:
                parents[-1].kids.append(n)
            out.append(n)
            walk(c, parents + [n])
    walk(root, [])
    return on_top(out)


def app_log(what):
    """The app's own account of the last action, kept beside the pictures."""
    x = sh("logcat -d | grep -E 'LibraryActions|LibraryOpener|LibraryFolder|JoyFolder|SafJoyFs|START u0' | tail -25")
    open(j.OUT + "/app_log.txt", "a", encoding="utf-8").write("== %s\n%s\n" % (what, x))


def listen(sec=7):
    """What the app told the person in the next few seconds: every sentence on the screen, the banner's included."""
    out, end = [], time.time() + sec
    while time.time() < end:
        for n in ui():
            if len(n.text) > 14 and n.text not in out:
                out.append(n.text)
        time.sleep(.3)
    return " | ".join(out)


def alive(what):
    n = sh("logcat -d -b crash | grep -c 'Process: %s'" % j.PKG).strip()
    check(n == "0", "%s: the app stays open (%s crashes)" % (what, n))
    if n != "0":
        open(j.OUT + "/crash_%s.txt" % re.sub(r"\W+", "_", what), "w").write(sh("logcat -d -b crash | tail -60"))
        sh("logcat -b crash -c")


def start(who):
    p = Person(who)
    fresh()
    sh("logcat -b crash -c; logcat -G 8M")
    to_lobby(p)
    sh("rm -rf /sdcard/Documents/JoyCreatorTest/*", 300)
    return p


def shut():
    """The app closed: whatever the last step left open (a sheet, a player) is not in the next one's way."""
    sh("am force-stop " + j.PKG)
    time.sleep(1)


# ---------------------------------------------------------------------------------------------------------------------------------

def walk_many():
    """2,000 files and every kind of broken or oddly named one: nothing is left out, and something shows soon."""
    start("many")
    put_mess()
    j.adb("push", TMP + "/long.mp4", F + "/Four hours.mp4", timeout=300)
    j.adb("push", TMP + "/long.m4a", F + "/Four hours of talk.m4a", timeout=300)
    j.adb("push", TMP + "/photo.jpg", F + "/Many/p 1.jpg")
    sh("cd %s/Many && for i in $(seq 2 1900); do cp 'p 1.jpg' \"p $i.jpg\"; done" % F, 300)
    sh("mkdir -p %s/A %s/B; cp '%s/Many/p 1.jpg' '%s/A/Beach day.jpg'; cp '%s/Many/p 1.jpg' '%s/B/Beach day.jpg'" % (F, F, F, F, F, F))
    for i in range(1, 61):
        if i % 20 == 1:
            sh("mkdir -p '%s/Trip %d/deep/deeper/deepest'" % (F, i))
        sh("cp '%s/Many/p 1.jpg' '%s/Trip %d/deep/deeper/deepest/t %d.jpg'" % (F, F, (i - 1) // 20 * 20 + 1, i))
    held = int(sh("find %s -type f -not -path '*/.*' | wc -l" % F).strip() or 0)
    say("INFO", "files in the folder: %d" % held)

    for visit in ("cold", "again"):
        sh("am force-stop " + j.PKG)
        lf.restart()
        sh("logcat -c")
        n = find("Open the library")
        t0 = now()
        tap_xy(n.cx, n.cy) if n else say("FAIL", "no way into the Library")
        time.sleep(1.5)
        shot("%s 2 s after the tap" % visit)
        f = wait_full()
        p = paints()
        shot("%s everything read" % visit)
        some = [x for x in p if x[1] >= 1]
        say("INFO", "%s: first paint %.1f s, first cards %s, everything %s (%s)" % (visit, p[0][0] - t0 if p else -1,
            "%.1f s" % (some[0][0] - t0) if some else "never", "%.1f s, %d cards" % (f[0] - t0, f[1]) if f else "never", p[:4]))
        check(bool(f) and f[0] - t0 < 15, "%s: %d files are all read within 15 s" % (visit, held))
        check(bool(some) and some[0][0] - t0 < 5, "%s: the first cards show within 5 s" % visit)
    f = f or (0, 0, "")
    alive("2,000 files read")

    # scrolling: to the end and back, then the memory it holds
    for i in range(12):
        swipe(540, 1700, 540, 300, 90)
        time.sleep(.35)
    shot("flung down")
    time.sleep(4)
    shot("flung down and rested")
    for i in range(14):
        swipe(540, 500, 540, 1800, 90)
        time.sleep(.3)
    time.sleep(2)
    alive("flinging through 2,000 files")
    say("INFO", "memory: " + " ".join(sh("dumpsys meminfo %s | grep -E 'TOTAL PSS|Java Heap:|Native Heap:'" % j.PKG).split()))

    # another order: once through all four and back
    for here in ("Sorted newest first", "Sorted by name", "Biggest first", "Sorted oldest first"):
        b = find(here)
        if not b:
            say("FAIL", "the order button does not say '%s'" % here)
            break
        sh("logcat -c")
        t0 = now()
        tap_xy(b.cx, b.cy)
        time.sleep(3)
        skipped = [int(x) for x in re.findall(r"Skipped (\d+) frames", sh("logcat -d -s Choreographer"))]
        say("INFO", "from '%s': the longest stop %d frames" % (here, max(skipped or [0])))
        check(max(skipped or [0]) < 60, "from '%s' to the next order without a stop of a second" % here)
    shot("back to newest first")
    alive("2,000 files in every order")

    # nothing silently left out
    gone = []
    for name in ODD:
        base = name.rsplit(".", 1)[0] if "." in name else name
        for end in (".vis", ".text", ".sprite", ".avatar", ".character", ".brush"):
            base = base[:-len(end)] if base.endswith(end) else base
        q = base.strip()[:40]
        n, names = door(q)
        if not n:
            gone.append(name)
            shot("not found " + re.sub(r"[^A-Za-z0-9 ]", "", name)[:30])
    check(not gone, "every odd file can be found in the Library; left out: %s" % (gone or "none"))
    n, names = door("Café menu")
    check(n == 1, "'Café' typed one way finds the file spelled the other way (%s)" % n)
    n, names = door("Beach day")
    for _ in range(4):          # the first count can be of a folder still being read
        if n == 2:
            break
        time.sleep(3)
        l = [x for x in sh("logcat -d -s LibraryDoor").splitlines() if "shown " in x]
        n = int(re.search(r"shown (\d+)", l[-1]).group(1)) if l else n
    check(n == 2, "two files of one name in two folders both show (%s)" % n)
    shot("the same name twice")
    n, _ = door("Four hours", kind=None)
    check(n == 2, "both four-hour files show (%s)" % n)
    time.sleep(8)
    shot("four hours")
    alive("searching")

    # each odd one is opened
    for name in ("تسجيل العيد", "half a film", "empty", "half a photo", "half a song", "words as film", "half a project", "half a drawing",
                 "half a look", "half a title", "half a sheet", "half a character", "half a pack", "half a font", "no ending", "Four hours"):
        shut()
        n, _ = door(name)
        if not n:
            say("INFO", "'%s' not opened: the Library shows %s" % (name, n))
            continue
        sh("logcat -c")
        # its own card: "half a look" also finds every supply called half something, "look" being a kind of supply
        card = [x for x in ui() if x.text == name and x.cy < 1700]
        tap_xy(card[0].cx, card[0].cy - 60) if card else tap_xy(270, 420)
        w = listen(5)
        shot("opened " + ({"تسجيل العيد": "arabic film"}.get(name) or name))
        say("INFO", "opened '%s': front %s; said %s" % (name, front(), w[:260]))
        app_log("opened " + name)
        alive("opening '%s'" % name)
        if name in ("half a look", "half a title", "half a character", "half a project", "half a drawing"):
            check("MainActivity" in front() and "can't be opened" in w, "a broken file says so and opens nothing else: '%s'" % name)
        if name == "half a project":
            shut()
            door(name, sheet=True)
            shot("the sheet of a broken project")
            row("Move to Trash")
            time.sleep(1)
            row("Tap again")
            time.sleep(6)
            left = sh("ls %s/Odd %s/.joycreator/Trash" % (F, F))
            check(left.count("half a project.joyproject") == 1 and "half a project.joyproject" in left.split("Trash:")[-1], "a broken project can be moved to Trash")
    # a second copy of a project, made with a file manager
    shut()
    j.adb("shell", "am start -n %s/com.fadcam.ui.RoomDoorActivity -e room studio --es seed_test 'TEST copied'" % j.PKG)
    time.sleep(15)
    back()
    time.sleep(6)
    own = [x for x in sh("find %s -name 'TEST copied*.joyproject' -type f -not -path '*/.joycreator/*'" % F).splitlines() if x.strip()]
    say("INFO", "the project's file: %s" % own)
    if own:
        shut()
        sh("mkdir -p '%s/Kept'; cp '%s' '%s/Kept/TEST copied by hand.joyproject'" % (F, own[0], F))
        n, names = door("TEST copied")
        shot("a project and a copy of it")
        check(n == 2, "a project and the copy of its file both show (%s: %s)" % (n, names))


def walk_behind():
    """Another app deletes, renames and swaps files while the Library is open: it says so, and its cards follow."""
    start("behind")
    make()
    sh("mkdir -p %s/Clips %s/Other" % (F, F))

    def put(*names):
        for n in names:
            j.adb("push", TMP + "/photo.jpg", "%s/Clips/%s.jpg" % (F, n))

    def gone_card(name, what):
        w = listen()
        app_log(what)
        shot(what)
        # the search box still says the name: the list itself says when nothing of that name is left
        still = not any("Nothing called" in x.text for x in ui())
        check(not still, "behind: %s: the card of a file that is gone leaves the list (said: %s)" % (what, w[:300]))
        alive(what)

    put("tapped", "renamed", "moved", "binned", "shared", "chosen 1", "chosen 2", "chosen 3", "keeper")
    # tapped
    door("tapped")
    sh("rm %s/Clips/tapped.jpg; logcat -c" % F)
    tap_xy(270, 420)
    gone_card("tapped", "opening a deleted file")
    for name, r1 in (("renamed", "Rename"), ("moved", "Move to another"), ("binned", "Move to Trash"), ("shared", "Share")):
        shut()
        door(name, sheet=True)
        if name == "renamed":
            row("Rename")
            time.sleep(2)
            sh("rm '%s/Clips/%s.jpg'; logcat -c" % (F, name))
            sh("input text newname")
            sh("input keyevent 66")
        elif name == "moved":
            row("=Move")
            time.sleep(4)
            shot("folders to move to")
            sh("rm '%s/Clips/%s.jpg'; logcat -c" % (F, name))
            n = find("Other") or find("Top of") or find("top of")
            tap_xy(n.cx, n.cy) if n else say("INFO", "no folder to tap")
        elif name == "binned":
            row("Move to Trash")
            time.sleep(1)
            sh("rm '%s/Clips/%s.jpg'; logcat -c" % (F, name))
            row("Tap again")
        else:
            sh("rm '%s/Clips/%s.jpg'; logcat -c" % (F, name))
            row("=Share")
            time.sleep(3)
            check("MainActivity" in front(), "behind: a file that is gone is not offered to other apps (front %s)" % front())
            if "MainActivity" not in front():
                back()
        gone_card(name, "%s of a deleted file" % r1)
    # several chosen, one of them gone
    shut()
    door("chosen")
    j.tap("Choose several", wait=2)
    j.tap("Choose all", wait=2) if find("Choose all") else [tap_xy(x, y) or time.sleep(.6) for x, y in ((270, 420), (800, 420), (270, 900))]
    shot("three chosen")
    sh("rm '%s/Clips/chosen 2.jpg'; logcat -c" % F)
    j.tap("Trash", exact=True, wait=1.5)
    if find("Tap again"):
        j.tap("Tap again", wait=0)
    w = listen(4)
    shot("two binned, one was gone")
    say("INFO", "batch said: " + w[-400:])
    left = sh("ls %s/Clips" % F)
    trash = sh("ls %s/.joycreator/Trash %s/.joycreator/trash 2>/dev/null" % (F, F))
    check("chosen 1" in trash and "chosen 3" in trash and "chosen" not in left, "behind: the two that were there are in the Trash (Clips: %s)" % left.split())
    j.tap("Undo", wait=6) if find("Undo") else None
    left = sh("ls %s/Clips" % F)
    check("chosen 1.jpg" in left and "chosen 3.jpg" in left, "behind: Undo brings both back (%s)" % left.split())
    # renamed by another app, and a new file with the same name: a rename in the Library must not write over it
    put("mine")
    shut()
    door("mine", sheet=True)
    row("Rename")
    time.sleep(2)
    sh("cp %s/Clips/keeper.jpg '%s/Clips/taken.jpg'; echo other > '%s/Clips/taken.jpg'" % (F, F, F))
    sh("input text taken; input keyevent 66")
    time.sleep(6)
    left = sh("ls -la %s/Clips" % F)
    check(sh("cat '%s/Clips/taken.jpg'" % F).strip() == "other" and left.count("taken") == 2, "behind: a rename to a name just taken keeps both files (%s)" % re.findall(r"\S*taken.*", left))
    # a whole folder goes away while it is being read
    sh("mkdir -p %s/Going" % F)
    sh("cd %s/Going && for i in $(seq 1 60); do mkdir -p d$i; cp ../Clips/keeper.jpg d$i/k$i.jpg; done" % F, 120)
    bad = 0
    for i in range(6):
        sh("cp -r %s/Going %s/Going%d" % (F, F, i), 120)
        sh("logcat -c")
        subprocess.Popen(["adb", "shell", "am start -n %s/com.fadcam.ui.RoomDoorActivity -e room library-new --ez all true -e q ''; sleep 1.%d; rm -r %s/Going%d" % (j.PKG, i, F, i)])
        wait_full(40)
        time.sleep(1)
        n = ui()
        if find("can't be reached", n) or not (find("keeper", n) or find("k1", n) or find("k6", n) or find("k", n)):
            bad += 1
            shot("folder went %d" % i)
    say("INFO", "behind: a folder deleted during the read: called unreachable %d of 6 times" % bad)
    check(bad == 0, "behind: one folder that goes during the read does not hide the rest")
    alive("a folder deleted during the read")


def fill():
    k = int(sh("df -k /data | tail -1").split()[3])
    # filled as an ordinary user, the way apps fill a phone: root also takes the room Android keeps back from them
    who = "" if sh("id -u").strip() != "0" else "su 2000 "
    sh(who + "fallocate -l %d /data/local/tmp/full.a" % ((k - 200000) * 1024))
    for f, bs, count in (("b", 65536, 8000), ("c", 4096, 400)):
        sh("%sdd if=/dev/zero of=/data/local/tmp/full.%s bs=%d count=%d 2>/dev/null; sync" % (who, f, bs, count), 180)
    say("INFO", "full (filled by user %s): %s / %s" % (sh(who + "id -u").strip(), sh("df -k /data | tail -1"), sh("ls -l /data/local/tmp | grep full").replace("\n", "; ")))


def room():
    sh("rm -f /data/local/tmp/full.*; sync")
    time.sleep(2)


def everything():
    """Every photo of the walk, wherever it is: name -> places."""
    return [x.replace(F + "/", "") for x in sh("find %s -name '*tidy*' -type f" % F).splitlines() if x.strip()]


def walk_full():
    """No room left on the phone: tidying the Library still works or says why, and no file is lost or loses its place."""
    start("full")
    make()
    sh("mkdir -p %s/Clips/Summer %s/Other" % (F, F))
    for i in range(1, 7):
        j.adb("push", TMP + "/photo.jpg", "%s/Clips/Summer/tidy %d.jpg" % (F, i))
    j.adb("push", TMP + "/photo.jpg", F + "/Other/there.jpg")
    door("tidy")
    j.ui = lf.ui = globals()["ui"] = plain_ui
    try:
        fill()
        for what, i in (("trash", 1), ("rename", 2), ("move", 3)):
            shut()
            door("tidy %d" % i, sheet=True)
            sh("logcat -c")
            if what == "trash":
                row("Move to Trash")
                time.sleep(1)
                row("Tap again")
                for k in range(4):
                    time.sleep(.7)
                    shot("full phone, trash, said %d" % (k + 1))
            elif what == "rename":
                row("Rename")
                time.sleep(2)
                sh("input text tidyNew; input keyevent 66")
            else:
                row("=Move")
                time.sleep(4)
                row("=Other")
            w = listen(8)
            shot("full phone, " + what)
            app_log("full: " + what)
            say("INFO", "full, %s: hidden folder: %s" % (what, sh("cd %s/.joycreator; ls -l | tr -s ' ' | cut -d' ' -f5,8-; tr -d '\\n' < trash.json" % F).replace("\n", "; ")[:500]))
            say("INFO", "full, %s: said %s" % (what, w[:400]))
            alive("%s on a full phone" % what)
        e = everything()
        say("INFO", "full: " + "; ".join(e))
        check(any("rash/" in x and "tidy 1" in x for x in e), "full: a file can be moved to Trash on a full phone")
        check("Other/tidy 3.jpg" in e, "full: a file can be moved to another folder on a full phone")
        check(len(e) == 6, "full: all six files are still there, once each (%d)" % len(e))
        door("tidy")
        shot("full phone, the list after")
        sh("logcat -d > /dev/null")
    finally:
        room()
    # the trashed one goes back where it came from
    sh("am force-stop " + j.PKG)
    if any("rash" in x for x in everything()):
        j.adb("shell", "am start -n %s/com.fadcam.MainActivity --es open_overlay trash" % j.PKG)
        time.sleep(10)
        shot("the Trash after")
        n = ui()
        say("INFO", "Trash says: " + " / ".join(x.text for x in n if x.text)[:300])
        c = find("tidy 1", n)
        if c:
            tap_xy(c.cx, c.cy)
            time.sleep(3)
            shot("the Trash, chosen")
        for w in ("Put back", "Restore"):
            if find(w):
                j.tap(w, wait=6)
                break
        time.sleep(3)
        shot("the Trash, put back")
    e = everything()
    check("Clips/Summer/tidy 1.jpg" in e, "full: the first file is, or comes back, where it was (%s)" % [x for x in e if "tidy 1" in x])
    door("tidy")
    shot("the list with room again")
    n, _ = door("tidy")
    check(n == 6, "full: the Library shows all six once there is room (%s)" % n)


def walk_denied():
    """Android's own 'Clear access' takes the folder away while the Library is open: nothing looks deleted, and it comes back."""
    start("denied")
    make()
    for i in range(1, 9):
        j.adb("push", TMP + "/photo.jpg", "%s/Clips/mine %d.jpg" % (F, i))
    lobby()
    library()
    time.sleep(6)
    shot("before")
    sh("am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:%s" % j.PKG)
    time.sleep(4)
    for w in ("Storage & cache", "Storage", "Clear access"):
        n = find(w, slow_ui(2))
        if n:
            tap_xy(n.cx, n.cy)
            time.sleep(3)
        if w == "Clear access":
            check(bool(n), "denied: Android's Clear access was found and pressed")
    shot("access cleared")
    held = sh("dumpsys activity permissions | grep -c JoyCreatorTest").strip()
    say("INFO", "denied: grants left on the folder: " + held)
    j.adb("shell", "am start -n %s/com.fadcam.MainActivity" % j.PKG)
    time.sleep(8)
    shot("the Library without its folder")
    n = ui()
    w = " / ".join(x.text for x in n if x.text)
    say("INFO", "denied, the Library says: " + w[:500])
    check("reach" in w or "choose" in w.lower() or "folder" in w, "denied: the Library says its folder can't be read")
    check("Nothing here yet" not in w and "Nothing in it has been deleted" in w, "denied: it does not say there is nothing")
    alive("the Library without its folder")
    back()
    time.sleep(6)
    n = ui()
    w = " / ".join(x.text for x in n if x.text)
    shot("the lobby without its folder")
    say("INFO", "denied, the lobby says: " + w[:500])
    check(not re.search(r"\b0 items", w) and "Nothing yet" not in w, "denied: the lobby does not say 0 items or nothing yet")
    alive("the lobby without its folder")
    have = sh("ls %s/Clips | wc -l" % F).strip()
    say("INFO", "denied, the way back:")
    lobby()
    library()
    time.sleep(5)
    if j.tap("Joy Creator folder settings", wait=5):
        shot("the way back")
        say("INFO", "folder settings says: " + " / ".join(x.text for x in ui() if x.text)[:400])
        alive("the folder settings")
    check(have == "8", "denied: the files themselves are untouched (%s of 8)" % have)


def walk_card():
    """The folder is on a card, and the card is pulled out with the Library open, a sheet up, and in the middle of tidying."""
    p = Person("card")
    fresh()
    make()
    sh("logcat -b crash -c")
    sh("sm set-virtual-disk true")
    time.sleep(6)
    disk = sh("sm list-disks").split()
    sh("sm partition %s public" % disk[0]) if disk else None
    time.sleep(10)
    v = [x.split() for x in sh("sm list-volumes public").splitlines() if "mounted" in x]
    if not v:
        say("INFO", "no virtual card on this emulator: nothing tested")
        return
    vol, card = v[0][0], v[0][2]
    C = "/storage/%s/JoyCreatorCard" % card
    sh("mkdir -p %s/Clips %s/Other" % (C, C))
    if "Clips" not in sh("ls " + C):
        j.adb("root")
        time.sleep(4)
        sh("mkdir -p /mnt/media_rw/%s/JoyCreatorCard/Clips /mnt/media_rw/%s/JoyCreatorCard/Other" % (card, card))
    try:
        to_lobby(p)
        for w, t in (("Setup", 4), ("Joy Creator folder", 5), ("Use a different folder", 8)):
            p.tap(w, wait=t)
        for ws, t in ((("Show roots",), 3), (("Virtual", "SD card", card), 4), (("JoyCreatorCard",), 3), (("USE THIS FOLDER", "ALLOW ACCESS TO"), 3), (("ALLOW",), 6)):
            for w in ws:
                n = find(w, slow_ui(2), w == "ALLOW")
                if n:
                    tap_xy(n.cx, n.cy)
                    time.sleep(t)
                    break
        shot("the card chosen")
        for i in range(1, 9):
            j.adb("push", TMP + "/photo.jpg", "%s/Clips/card %d.jpg" % (C, i))
        n, _ = door("card")
        if not check(n == 8, "card: the eight files on the card show (%s)" % n):
            return
        door("card 1", sheet=True)
        sh("sm unmount " + vol)
        time.sleep(1)
        sh("logcat -c")
        row("Move to Trash")
        time.sleep(1)
        row("Tap again")
        w = listen(9)
        shot("card out, binning")
        say("INFO", "card out, binning: %s" % w[:400])
        alive("binning with the card out")
        n, _ = door("card")
        shot("card out, the list")
        w = " / ".join(x.text for x in ui() if x.text)
        say("INFO", "card out, the list says: " + w[:400])
        check("reach" in w, "card: the Library says the folder can't be reached")
        check("Nothing here yet" not in w and "Nothing in it has been deleted" in w, "card: it does not say there is nothing")
        back()
        back()
        time.sleep(5)
        w = " / ".join(x.text for x in ui() if x.text)
        shot("card out, the lobby")
        say("INFO", "card out, the lobby says: " + w[:400])
        check(not re.search(r"\b0 items", w) and "Nothing yet" not in w, "card: the lobby does not say 0 items or nothing yet")
        alive("the lobby with the card out")
        sh("sm mount " + vol)
        time.sleep(8)
        n, _ = door("card")
        shot("card back")
        check(n == 8, "card: all eight are back with the card (%s)" % n)
        # out in the middle of binning several
        j.tap("Choose several", wait=2)
        if not (find("Choose all") and j.tap("Choose all", wait=2)):
            for y in (420, 900, 1380, 1860):
                for x in (270, 800):
                    tap_xy(x, y)
                    time.sleep(.5)
        shot("all on the card chosen")
        check("0 chosen" not in " ".join(x.text for x in ui()), "card: the cards are chosen before it is pulled")
        j.tap("Trash", exact=True, wait=1)
        if find("Tap again"):
            tap_xy(find("Tap again").cx, find("Tap again").cy)
        time.sleep(.6)
        sh("sm unmount " + vol)
        w = listen(9)
        shot("card out in the middle of binning")
        say("INFO", "card out mid-binning: %s" % w[:400])
        alive("card out in the middle of binning")
        sh("sm mount " + vol)
        time.sleep(8)
        e = [x for x in sh("find %s -name '*card *.jpg*' -type f" % C).splitlines() if x.strip()]
        say("INFO", "card: after the pull: " + "; ".join(x.replace(C + "/", "") for x in e))
        check(len(e) == 8, "card: all eight files exist, once each (%d)" % len(e))
        half = [x for x in e if "/Clips/" in x and not re.search(r"/card \d\.jpg$", x)]
        check(not half, "card: none is left under a Trash name in its own folder (%s)" % half)
    finally:
        sh("sm set-virtual-disk false")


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
