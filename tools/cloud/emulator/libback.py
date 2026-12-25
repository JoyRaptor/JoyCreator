"""Undo of a Move to Trash for takes in a folder the person picked, on a full card too, and Studio's note about a large film.

  python3 libback.py <walk>   walks at the bottom: outside, full, large, behind. Emulator only: it wipes the app and makes a virtual card.

The full phone is a full memory card: the recordings folder lies on a virtual one, and only that is filled. Android keeps such a card
in one file of 512 MB, so the phone's own storage never fills up, and gets that room back when the card is taken away: here, and in the
script's trap when this is cut off. The filler goes with it.
"""
import os
import re
import struct
import subprocess
import sys
import time
from urllib.parse import unquote

import lobfirst as lf       # first: it gives jbout the quick reading of the screen, which stfirst copies
import libmess as lm
import stfirst as st
import jbout as j
from lobfirst import F, slow_ui, ui

sh, say, check, shot, find, tap_xy, swipe, back, front = j.sh, j.say, j.check, j.shot, j.find, j.tap_xy, j.swipe, j.back, j.front
DOCS = "/sdcard/Documents"
ONE, TWO = "TEST takes one", "TEST takes two"
TRASH = j.FILES + "/Trash"
FILM, PICTURE = "Camera/Back/TEST beach.mp4", "FadShot/Back/TEST kitten.jpg"
STILL = "Restored 0 of 1. The rest couldn't be restored and is still in the Trash."
OLD_FOLDER = "Its old folder can't be reached, so it is at the top of your recordings folder."
MB = 1024 * 1024
TMP = "/tmp/libback"


def on_emulator():
    """These walks wipe the app and everything in it: never on a phone. Asked before anything is touched; no clear answer is a no."""
    said = sh("getprop ro.kernel.qemu; getprop ro.boot.qemu; getprop ro.hardware").split()
    return ("1" in said or "ranchu" in said or "goldfish" in said) and not any(w in " ".join(said) for w in ("error", "more", "unauthorized"))

# ---- what the walks share

def make():
    """A small film and a picture. big() makes a film of any size of it."""
    os.makedirs(TMP, exist_ok=True)
    if subprocess.run("command -v ffmpeg", shell=True, capture_output=True).returncode:
        subprocess.run("sudo apt-get install -y -q ffmpeg >/dev/null 2>&1", shell=True)
    lm.run("ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i", "testsrc2=size=320x180:rate=15:duration=4", "-c:v", "libx264",
           "-preset", "veryfast", "-pix_fmt", "yuv420p", TMP + "/film.mp4")
    lm.run("ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i", "testsrc2=size=320x240:rate=1:duration=1", "-frames:v", "1", TMP + "/picture.jpg")


def big(mb):
    """The film with an empty box at its end, which every player skips: a real film of that many MB."""
    p = "%s/film%d.mp4" % (TMP, mb)
    with open(p, "wb") as f:
        f.write(open(TMP + "/film.mp4", "rb").read())
        f.write(struct.pack(">I", mb * MB) + b"free" + os.urandom(mb * MB - 8))
    return p


def there(path):
    return sh("[ -f '%s' ] && echo yes" % path).strip() == "yes"


def md5(path):
    m = re.match(r"[0-9a-f]{32}", sh("md5sum '%s'" % path).strip())
    return m.group(0) if m else "none"


def files(top):
    return sorted(x.replace(top + "/", "") for x in sh("find '%s' -type f" % top).splitlines() if x.startswith(top))


def until(fn, sec):
    end = time.time() + sec
    while True:
        got = fn()
        if got or time.time() > end:
            return got
        time.sleep(.3)


def card_of(name, nodes=None):
    """The Library's card of that name: not the search box, which says the name too."""
    return next((n for n in (nodes if nodes is not None else ui()) if name in n.desc and "EditText" not in n.cls and n.b[3] - n.b[1] > 150), None)


def watch(sec, name=None, words=None, picture=None):
    """The next few seconds as the person sees them: (every sentence said, whether the card `name` came up). Stops early once both were seen."""
    said, came, end = [], False, time.time() + sec
    while time.time() < end:
        n = ui()
        for x in n:
            if len(x.text) > 14 and x.text not in said:
                said.append(x.text)
                if words and words in x.text and picture:
                    say("LOOK", "%s (%s)" % (picture, os.path.basename(shot(picture))))
        came = came or bool(name and card_of(name, n))
        if (came or not name) and (not words or any(words in s for s in said)):
            break
        time.sleep(.2)
    return " | ".join(said), came


def picked():
    """The recordings folder the app has kept, as a readable path."""
    m = re.search(r'name="custom_storage_uri">([^<]*)<', sh("run-as %s cat shared_prefs/app_prefs.xml" % j.PKG))
    return unquote(m.group(1)) if m else ""


def keep(what):
    """The walk is stuck: a picture, and all that Android says is on the screen, whosever window it is."""
    path = shot(what)
    n = slow_ui(2)
    with open(os.path.splitext(path)[0] + ".txt", "w", encoding="utf-8") as f:
        f.write("front: %s\n" % front() + "".join("%s  text=%r desc=%r id=%s %s\n" % (x.b, x.text, x.desc, x.rid, x.cls) for x in n))
    say("INFO", "%s: on the screen: %s" % (what, " / ".join(x.text or x.desc for x in n if x.text or x.desc)[:500]))


def pick_folder(name, card=None):
    """Settings, Where recordings are saved, another folder, Android's own picker. card: the memory card's id when it is on one."""
    lm.shut()
    sh("am start -n %s/com.fadcam.MainActivity --es open_overlay settings" % j.PKG)
    time.sleep(9)
    ok = lm.row("Where recordings are saved")
    time.sleep(4)
    n = st.by_id("row_storage_mode") or find("Storage Location")
    if ok and n:
        tap_xy(n.cx, n.cy)
        time.sleep(3)
        ok = j.tap("Change Custom Folder", wait=6) or j.tap("Select Custom Location", wait=6)
    roots = more = False            # the picker's list of places is open; its menu was asked for the phone's own storage
    for _ in range(26 if ok and n else 0):
        if j.PKG in front():
            if picked().endswith(name):
                break
            time.sleep(2)
            continue
        n = slow_ui(2)
        own = find('ALLOW ACCESS TO "%s"' % name, n) or (find("USE THIS FOLDER", n) if find("Files in " + name, n) else None)
        hit = find("ALLOW", n, True) or own or find(name, n, True)
        if not hit and roots:
            hit = next((x for x in (find(w, n) for w in (("Virtual", "SD card", card) if card else ("Android SDK", "AOSP", "sdk"))) if x), None)
            roots = False
            if not hit and not more:        # it opens on Downloads, and lists the phone's own storage only when asked to (run 51796626806)
                back()
                time.sleep(2)
                more = j.tap("More options", slow_ui(2), wait=2)
                n = slow_ui(2)
                hit = find("Show internal storage", n) or find("Show SD card", n)
                if not hit:
                    keep("the picker's menu")
                    back()
                    continue
        elif not hit and not card:
            hit = find("Documents", n, True)
        if not hit:
            hit = find("Show roots", n)
            roots = bool(hit)
        if hit:
            tap_xy(hit.cx, hit.cy)
        time.sleep(3)
    ok = picked().endswith(name)
    if not ok:
        keep("folder not picked")
    return check(ok, "'%s' is the recordings folder now (%s)" % (name, picked() or "none"))


def look(name, sheet=False):
    """The Library on that name. A picked folder is only read again when something tells the app: a new file of its own does."""
    n = 0
    for k in range(4):
        sh("mkdir -p '%s/Joy Creator'; echo %f > '%s/Joy Creator/TEST nudge.txt'" % (j.FILES, time.time(), j.FILES))
        lm.shut()
        n, names = lm.door(name, sheet)
        if n:
            break
        time.sleep(4)
    return check(n == 1, "the Library shows '%s' once (%s)" % (name, n))


def to_trash(name, top, rel, meanwhile=None):
    """Move to Trash from its sheet. True once it is gone from the folder and from the list, with the Undo pill on the screen (returned)."""
    if not look(name, sheet=True):
        shot("not listed " + name)
        return None
    if not lm.row("Move to Trash"):
        return check(False, "'%s' has a Move to Trash" % name) or None
    time.sleep(.8)
    lm.row("Tap again")
    if meanwhile:
        sh("i=0; while [ -f '%s/%s' ] && [ $i -lt 200 ]; do i=$((i+1)); sleep .1; done; %s" % (top, rel, meanwhile), 90)
    off, pill, end = False, None, time.time() + 20
    while time.time() < end and not (off and pill):
        n = ui()
        off = off or bool(find("Nothing called", n)) and not card_of(name, n)
        pill = find("Undo", n, True)
        time.sleep(.1)
    # without these two, "it is there again" would prove nothing
    ok = check(not there("%s/%s" % (top, rel)), "'%s' is out of its folder" % name)
    ok = check(off, "'%s' is off the list" % name) and ok
    ok = check(bool(pill), "an Undo is offered for '%s'" % name) and ok
    if not ok:
        shot("trashing " + name)
    return pill if ok else None


def restore_from_trash(name, words=None, picture=None):
    """Recently deleted: hold it, Restore, Original Location. What was said."""
    lm.shut()
    sh("am start -n %s/com.fadcam.MainActivity --es open_overlay trash" % j.PKG)
    time.sleep(9)
    n = card_of(name) or find(name)
    if not check(bool(n), "'%s' is in the Trash screen" % name):
        shot("not in the Trash screen")
        return ""
    swipe(n.cx, n.cy, n.cx, n.cy, 1000)
    time.sleep(2)
    if not j.tap("Restore", exact=True, wait=3) or not j.tap("Original Location", wait=0):
        shot("no way to restore")
        check(False, "the Trash screen offers Restore, Original Location")
        return ""
    return watch(12, None, words or "Restored", picture)[0]


def part_files(top):
    return [x for x in files(top) if x.endswith(".joytmp") or os.path.basename(x) == ".joytmp"]


# ---- the walks

def walk_outside():
    """Point 1: a film and a picture from rooms of a picked folder, trashed and undone. Then a film whose old folder is no longer the picked one."""
    lm.start("outside")
    make()
    one, two = DOCS + "/" + ONE, DOCS + "/" + TWO
    old = "Camera/Back/TEST attic.mp4"
    try:
        sh("rm -rf '%s' '%s'; mkdir -p '%s/Camera/Back' '%s/FadShot/Back' '%s'" % (one, two, one, one, two))
        j.adb("push", TMP + "/film.mp4", one + "/" + FILM)
        j.adb("push", big(1), one + "/" + old)
        j.adb("push", TMP + "/picture.jpg", one + "/" + PICTURE)
        was, held = {r: md5(one + "/" + r) for r in (FILM, PICTURE, old)}, files(one)
        if not check(len(held) == 3 and "none" not in was.values(), "outside: three takes lie in the folder (%s)" % held) or not pick_folder(ONE):
            return
        for what, rel in (("film", FILM), ("picture", PICTURE)):
            name = os.path.basename(rel)[:-4]
            pill = to_trash(name, one, rel)
            if not pill:
                continue
            tap_xy(pill.cx, pill.cy)
            said, came = watch(20, name, "Restored", what + " is back")
            shot(what + " after Undo")
            check("Restored 1 item." in said and "old folder" not in said, "outside: %s: Undo says it is back, and nothing else (%s)" % (what, said[:300]))
            check(came, "outside: %s: its card is on the list again, the Library not reopened" % what)
            check(md5(one + "/" + rel) == was[rel], "outside: %s: whole, under its own name in its own room (%s)" % (what, rel))
            check(files(one) == held, "outside: %s: nothing else came with it (%s)" % (what, files(one)))
            lm.alive("Undo of a " + what)

        name = os.path.basename(old)[:-4]
        if to_trash(name, one, old) and pick_folder(TWO):
            said = restore_from_trash(name, OLD_FOLDER, "the sentence about the old folder")
            check(OLD_FOLDER in said, "outside: old folder: it says so (%s)" % said[:300])
            check(files(two) == [os.path.basename(old)] and md5(two + "/" + os.path.basename(old)) == was[old],
                  "outside: old folder: whole, at the top of the folder picked now (%s)" % files(two))
            lm.alive("a film whose old folder is not the picked one")
    finally:
        sh("rm -rf '%s' '%s' '%s/Joy Creator/TEST nudge.txt'" % (one, two, j.FILES))


def memory_card():
    """A virtual memory card: (its id, its path past the app). Up to 512 MB of the phone's room until it is taken away."""
    sh("sm set-virtual-disk true")
    disk = until(lambda: re.search(r"disk:\S+", sh("sm list-disks")), 40)
    if disk:
        sh("sm partition %s public" % disk.group(0), 120)
    v = disk and until(lambda: re.search(r"public:\S+ mounted (\S+)", sh("sm list-volumes all")), 60)
    return (v.group(1), "/mnt/media_rw/" + v.group(1)) if v else None


def free_kb(path):
    return int(sh("df -k '%s' | tail -1" % path).split()[3])


def walk_full():
    """Point 2: the card is full when Undo writes the film back. Nothing of it is left there, it says the film is still in the Trash, and it is."""
    lm.start("full")
    make()
    phone = free_kb("/data")
    try:
        card = memory_card()
        if not check(bool(card), "full: this emulator has a virtual card (without one nothing is tested)"):
            return
        cid, raw = card
        check(free_kb("/data") > 600 * 1024, "full: the phone itself keeps its room (%d MB)" % (free_kb("/data") // 1024))
        name, top = "TESTcard", raw + "/TESTcard"
        sh("mkdir -p '%s/Camera/Back'" % top)
        # by way of the phone: adb itself cannot give a file on a card an owner, and takes it away again
        why = j.adb("push", big(12), "/data/local/tmp/film12.mp4", timeout=120)
        why = "%s | %s" % (why, sh("cp /data/local/tmp/film12.mp4 '%s/%s'; rm /data/local/tmp/film12.mp4; sync; id -un; ls -lR '%s'" % (top, FILM, top), 120))
        was = md5(top + "/" + FILM)
        if not check(was != "none", "full: the film is on the card" + (" (%s)" % str(why)[-400:] if was == "none" else "")) or not pick_folder(name, cid):
            return
        # about 1 MB free now; the film gives 12 back as it goes, and all but 5 of those are taken at once: the way back begins, and cannot end
        sh("dd if=/dev/zero of='%s/filler1' bs=1048576 count=%d; sync" % (raw, free_kb(raw) // 1024 - 1), 300)
        say("INFO", "full: %d KB free on the card before" % free_kb(raw))
        pill = to_trash("TEST beach", top, FILM, "dd if=/dev/zero of='%s/filler2' bs=1048576 count=8; sync" % raw)
        left = free_kb(raw)
        if not pill or not check(1024 < left < 11 * 1024, "full: there is room for a part of the film, not for all of it (%d KB)" % left):
            return
        spy = subprocess.Popen(["adb", "shell", "for i in $(seq 1 150); do ls -l '%s/Camera/Back'; sleep .1; done" % top], stdout=subprocess.PIPE)
        tap_xy(pill.cx, pill.cy)
        said, _ = watch(15, None, "Restored", "the sentence about still in the Trash")
        shot("full card after Undo")
        parts = [int(x) for x in re.findall(r"\s(\d+) \d{4}-\S+ \S+ [^\n]*\.(?:joytmp|mp4)", spy.communicate(timeout=60)[0].decode("utf-8", "replace"))]
        say("INFO", "full: the largest part seen while it tried: %d KB" % (max(parts or [0]) // 1024))
        check(STILL in said, "full: it says the film is still in the Trash (%s)" % said[:300])
        on_card = [x for x in files(raw) if not x.startswith("filler")]
        check(not [x for x in on_card if "TEST beach" in x or "joytmp" in x], "full: no part of the film is left on the card (%s)" % on_card)
        held = [x for x in files(TRASH) if "TEST beach" in x]
        check(len(held) == 1 and md5(TRASH + "/" + held[0]) == was, "full: the film is whole in the Trash (%s)" % held)
        check("TEST beach" in sh("run-as %s cat files/trash_metadata.json" % j.PKG), "full: and on the Trash's list")
        lm.alive("Undo on a full card")
        sh("rm -f '%s'/filler*; sync" % raw)
        said = restore_from_trash("TEST beach")
        check(md5(top + "/" + FILM) == was and not part_files(top), "full: with room again it comes back whole to its own room (%s; %s)" % (files(top), said[:200]))
        lm.alive("Restore once there is room")
    finally:
        sh("sm set-virtual-disk false", 90)
        sh("rm -f '%s/Joy Creator/TEST nudge.txt'" % j.FILES)
        time.sleep(4)
        gone = "mounted" not in sh("sm list-volumes public")
        check(gone, "full: the card is taken away again")
        now = until(lambda: (lambda k: k if k > phone - 200 * 1024 else 0)(free_kb("/data")), 20) or free_kb("/data")
        check(now > phone - 200 * 1024, "full: the phone has its room back for the next test (%d MB before, %d MB after)" % (phone // 1024, now // 1024))


def studio(p, name):
    """A project of its own, open in Studio."""
    lm.shut()
    sh("am start -n %s/com.fadcam.ui.RoomDoorActivity -e room studio --es seed_test '%s'" % (j.PKG, name))
    ok = check(st.wait_editor(), "large: Studio opens on '%s'" % name)
    st.coach(p)
    return ok


def to_the_picker(p):
    """Add, Video clip, Android's picker."""
    if not st.tool(p, "tool_add_asset", "Add"):
        return False
    p.tap("Video clip", wait=4)
    n = ui()
    if find("Browse files", n):
        p.tap("Browse files", n, wait=6)
    return True


def to_the_film(p, name):
    """Down to the film in Android's picker. The film, not tapped yet: what follows is a matter of seconds."""
    if not to_the_picker(p):
        return None
    n = slow_ui(2)
    if not find(name, n):
        p.tap("Show roots", n)
        p.tap("Downloads", wait=3)
        n = slow_ui(2)
    hit = find(name, n)
    check(bool(hit), "large: the picker shows " + name)
    return hit


# On the phone itself, so that no second is lost on the way: the film is tapped, and as soon as Studio has taken it Back is pressed until Studio is left.
LEAVE = """input tap %d %d; i=0
while [ $i -lt 150 ]; do logcat -d -b main | grep -q 'Skipping copy for large file' && break; i=$((i+1)); sleep .1; done
k=0; w=0; seen=
while [ $k -lt 9 ] && [ $w -lt 60 ]; do
  case "$(dumpsys activity activities | grep -m1 ResumedActivity)" in
    *FaditorEditorActivity*) seen=1; input keyevent 4; k=$((k+1)); sleep .15;;
    *) [ -n "$seen" ] && break; w=$((w+1)); sleep .1;;
  esac
done
echo "left $(date +%%s.%%N) backs $k" """


def walk_large():
    """Point 3: the note about a film over 25 MB from outside the folder: after a question answered late, its Ask Joybot, one for several
    films, and none once Studio is left, with the question open or before the note is due."""
    p = lm.start("large")
    make()
    names = ["TEST large %s.mp4" % x for x in ("one", "two", "three")]
    try:
        for i, x in enumerate(names):
            j.adb("push", big(30 + i), "/sdcard/Download/" + x, timeout=180)
            sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Download/%s'" % x.replace(" ", "%20"))
        p.goal("add large films")
        # Studio is left by Home while it asks whether to transcribe the film
        if not studio(p, "TEST asked"):
            return
        hit = to_the_film(p, names[0])
        if not hit:
            return
        sh("logcat -b main -c")
        tap_xy(hit.cx, hit.cy)
        asked = until(lambda: find("Transcribe this video"), 25)
        sh("input keyevent 3")
        said = lm.listen(9)
        check(bool(asked), "large: Studio asks whether to transcribe the film")
        check("large file" not in said and "Ask Joybot" not in sh("logcat -d -b main -s JoyBanner"), "large: left while it asks: no note comes (%s)" % said[:200])
        # and it doesn't count as said: back in Studio (the last app, twice the button for it) the question is still there, and the note follows it
        sh("input keyevent 187; sleep .2; input keyevent 187")
        if check(bool(until(lambda: st.EDITOR in front() and find("Transcribe this video"), 12)), "large: back in Studio it still asks"):
            j.tap("Not now", exact=True, wait=0) or j.tap("OK", exact=True, wait=0)
            # Home again in the 3.5 s before the note is due: nobody would see it, so it waits until Studio is in front
            sh("sleep .5; input keyevent 3; sleep 7")
            check("Ask Joybot" not in sh("logcat -d -b main -s JoyBanner"), "large: away when the note is due: it is not said to nobody")
            sh("input keyevent 187; sleep .2; input keyevent 187")
            said, _ = watch(14, None, "This is a large file", "the note after coming back")
            check("This is a large file" in said, "large: answered after coming back, the note comes (%s)" % said[:200])
        lm.alive("Studio left while it asks")
        # one: the person takes six seconds to answer, and wants no such question again
        if not studio(p, "TEST large"):
            return
        hit = to_the_film(p, names[0])
        if not hit:
            return
        sh("logcat -b main -c")
        tap_xy(hit.cx, hit.cy)
        if check(bool(until(lambda: find("Transcribe this video"), 25)), "large: it asks again in another project"):
            time.sleep(6)
            shot("the question about transcribing")
            check("Ask Joybot" not in sh("logcat -d -b main -s JoyBanner"), "large: while the question is open the note waits")
            j.tap("Don't ask me again", wait=1)
            j.tap("Not now", exact=True, wait=0) or j.tap("OK", exact=True, wait=0)
            said, _ = watch(14, None, "This is a large file", "the note after a slow answer")
            check("This is a large file" in said, "large: answered after 6 s, the note can still be read (%s)" % said[:200])
        lm.alive("adding a large film")
        # two: no question any more
        hit = to_the_film(p, names[1])
        if not hit:
            return
        sh("logcat -b main -c")
        tap_xy(hit.cx, hit.cy)
        said, _ = watch(30, None, "This is a large file", "the note about a large film")
        check("This is a large file" in said and "Joybot can bring it into your Joy Creator folder." in said, "large: the note comes, whole (%s)" % said[:300])
        at = until(lambda: re.search(r"pill 'Ask Joybot' at (\d+),(\d+)", sh("logcat -d -b main -s JoyBanner")), 5)
        if check(bool(at), "large: its Ask Joybot is on the screen"):
            tap_xy(int(at.group(1)), int(at.group(2)))
            check(until(lambda: "ChatAssistantActivity" in front(), 10), "large: Ask Joybot opens Joybot (front: %s)" % front())
            time.sleep(2)
            say("LOOK", "Joybot after Ask Joybot (%s)" % os.path.basename(shot("Joybot after Ask Joybot")))
        lm.alive("Ask Joybot")

        # several at once: one note
        if not studio(p, "TEST several") or not to_the_picker(p):
            return
        sh("logcat -b main -c")
        st.pick(p, names)
        came = until(lambda: "Ask Joybot" in sh("logcat -d -b main -s JoyBanner"), 40)
        said = lm.listen(12)
        notes = sh("logcat -d -b main -s JoyBanner").count("'Ask Joybot'")
        check(came and notes == 1, "large: three films at once: one note (%d; %s)" % (notes, said[:200]))
        got = len(st.project().get("timeline", {}).get("clips", []))
        check(got >= 4, "large: and all three are in the film (%d clips)" % got)
        lm.alive("three large films at once")

        # three: Studio is left within the 3.5 s before the note. A new project each time: a film is spoken of once a session.
        for k in range(3):
            if not studio(p, "TEST leaving %d" % (k + 1)):
                return
            hit = to_the_film(p, names[2])
            if not hit:
                return
            sh("logcat -b main -c")
            out = sh(LEAVE % (hit.cx, hit.cy), 90)
            took = re.search(r"([\d.]+) .*Skipping copy for large file", sh("logcat -d -b main -v epoch"))
            left = re.search(r"left ([\d.]+) backs (\d+)", out)
            after = float(left.group(1)) - float(took.group(1)) if took and left else -1
            say("INFO", "large: try %d: Studio left %.1f s after it took the film (%s)" % (k + 1, after, out.strip()[-60:]))
            if 0 <= after < 3.3 and st.EDITOR not in front():
                break
            lm.alive("leaving Studio, try %d" % (k + 1))
        else:
            check(False, "large: Studio could not be left before the note was due: nothing is proven")
            return
        said = lm.listen(9)
        log = sh("logcat -d -b main")
        say("LOOK", "after leaving Studio at once (%s)" % os.path.basename(shot("after leaving Studio at once")))
        check("large file" not in said and "Ask Joybot" not in log, "large: Studio left at once: no note comes after it (%s)" % said[:200])
        check("BadTokenException" not in log, "large: and nothing tried to show itself in the Studio that was left")
        say("INFO", "large: windows left behind: %d" % log.count("WindowLeaked"))
        lm.alive("leaving Studio at once")
    finally:
        sh("rm -f /sdcard/Download/TEST*large*.mp4")


def project_file(name):
    """The project in the app, or ''."""
    return sh("run-as %s sh -c 'grep -l \"%s\" files/faditor/projects/*/project.json 2>/dev/null'" % (j.PKG, name)).strip()


def in_folder(name, trash=False):
    top = F + "/.joycreator/Trash" if trash else F
    return [x for x in files(top) if name in x and (trash or not x.startswith(".joycreator/"))]


def sheet_row(n):
    """Where Move to Trash is on this card's sheet, and the swipe it needs first, for a hand that goes too fast to look."""
    swipe(n.cx, n.cy, n.cx, n.cy, 800)
    time.sleep(3)
    row, first = find("Move to Trash"), ""
    if not row or row.cy > lf.H - 40:
        first = "input swipe 540 1700 540 900 300; sleep 1; "
        sh(first)
        time.sleep(1)
        row = find("Move to Trash")
    back()
    time.sleep(1)
    return (row.cx, row.cy, first) if row else None


def walk_behind():
    """Point 4: a project and a picture trashed one right behind the other. The Undo on the screen is the later one's; both ways round, it brings back only its own."""
    lm.start("behind")
    make()

    def seed(name):
        lm.shut()
        sh("am start -n %s/com.fadcam.ui.RoomDoorActivity -e room studio --es seed_test '%s'" % (j.PKG, name))
        st.wait_editor()
        back()
        until(lambda: st.EDITOR not in front(), 5) or back()
        return until(lambda: [x for x in in_folder(name) if x.endswith(".joyproject")], 60)

    for word, first in (("red", "project"), ("blue", "picture")):
        project, picture = "TEST duo " + word, "Snap duo " + word
        # the one trashed second is the newest: it stays in the first place when the other card goes
        for what in (("project", "picture") if first == "project" else ("picture", "project")):
            if what == "picture":
                j.adb("push", TMP + "/picture.jpg", "%s/%s.jpg" % (F, picture))
                sh("touch '%s/%s.jpg'" % (F, picture))
            else:       # its copy in the folder goes to the Trash in a job of its own, after the move: that is the one that could be mixed up
                check(bool(seed(project)), "behind: %s: the project has its copy in the folder" % word)
            time.sleep(3)
        lm.shut()
        n, names = lm.door("duo " + word)
        time.sleep(2)
        nodes = ui()
        a, b = (card_of(x, nodes) for x in ((project, picture) if first == "project" else (picture, project)))
        if not check(n == 2 and a and b, "behind: %s: both cards show (%s: %s)" % (word, n, names)):
            shot("behind, cards " + word)
            continue
        if not check((b.cy, b.cx) < (a.cy, a.cx), "behind: %s: the one to go second stands first" % word):
            continue
        ra, rb = sheet_row(a), sheet_row(b)
        if not check(ra and rb, "behind: %s: both have a Move to Trash" % word):
            continue

        def go(c, r):
            return "input swipe %d %d %d %d 700; sleep 2; %sinput tap %d %d; sleep .6; input tap %d %d" % (c.cx, c.cy, c.cx, c.cy, r[2], r[0], r[1], r[0], r[1])

        def gone(what):
            return not project_file(project) if what == "project" else not in_folder(picture)
        second = "picture" if first == "project" else "project"
        sh("logcat -b main -c")
        sh(go(a, ra) + "; sleep .7; " + go(b, rb), 60)
        until(lambda: gone(second), 15)
        time.sleep(2)        # the first one's Undo may still come up for a moment, before the second's takes its place
        shot("behind, both trashed " + word)
        both = gone(first) and gone(second)
        pill = until(lambda: find("Undo", None, True), 8)
        say("INFO", "behind: %s: " % word + " / ".join(re.sub(r"\s+", " ", x)[6:] for x in sh("logcat -d -b main | grep 'trash timing'").splitlines())[:500])
        if not check(both, "behind: %s: both are in the Trash" % word) or not check(bool(pill), "behind: %s: an Undo is offered" % word):
            continue
        tap_xy(pill.cx, pill.cy)
        said, _ = watch(12, None, "Restored", "behind, Undo " + word)
        until(lambda: not gone(second), 10)
        time.sleep(3)
        shot("behind, after Undo " + word)
        check("Restored 1 item." in said, "behind: %s: Undo speaks of one thing (%s)" % (word, said[:200]))
        check(not gone(second), "behind: %s first, then the %s: Undo brings the %s back" % (first, second, second))
        check(gone(first) and in_folder(project if first == "project" else picture, trash=True),
              "behind: %s first, then the %s: the %s stays in the Trash" % (first, second, first))
        lm.alive("a %s and a %s trashed one behind the other" % (first, second))


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    if not on_emulator():
        say("FAIL", "this is not an emulator: nothing was touched and nothing tested")
        sys.exit(1)
    if sys.argv[1:] == ["only-emulator"]:       # the scripts ask this before their first step
        sys.exit(0)
    try:
        for walk in sys.argv[1:]:
            WALKS[walk]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
