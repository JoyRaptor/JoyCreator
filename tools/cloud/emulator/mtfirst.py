"""MusicScape's and TitleScreen's first five minutes on a fresh install, as the same people as spfirst.py.

  python3 mtfirst.py <walk>      music_artist, music_pro, music_toddler, title_artist, title_pro, title_toddler.

MusicScape: the lobby, a song of one's own, a look one likes, into Studio (the pro also wants a video to post).
TitleScreen: the lobby, one's own words, a look one likes, shared as a picture (artist) or into Studio (pro).
Counts touches and doubts. Needs adb, $OUT, $PKG.
"""
import os
import random
import sys
import time

import avfirst as av
import jbfirst as f
import jbout as j
import spfirst as sp
from jbout import back, check, crashes, find, front, say, sh, shot, swipe, tap_xy

ASSETS = os.path.dirname(os.path.abspath(__file__)) + "/assets/"
SONG = "my_song.mp3"


def music(): return "VisLabActivity" in front()
def title(): return "TextLabActivity" in front()
def studio(): return "FaditorEditorActivity" in front()


# both rooms draw all the time, so uiautomator never answers there: the app's own dump is read
av.room = lambda: music() or title()
av.ALL = " --ez all true"
ui, seen, Person = av.ui, f.seen, f.Person


def small():
    """Half the pixels, the same layout: the emulator draws in software, and at full size MusicScape stood still for minutes."""
    w, h = j.size_now
    d = int(sh("wm density").split()[-1])
    sh("wm size %dx%d; wm density %d" % (w // 2, h // 2, d // 2))
    j.size_now = (w // 2, h // 2)
    time.sleep(3)


def fresh():
    sh("rm -r /sdcard/Documents/JoyCreatorTest; mkdir -p /sdcard/Documents/JoyCreatorTest /sdcard/Download")
    j.adb("push", ASSETS + "edge_media/emu_tune.mp3", "/sdcard/Download/" + SONG)
    sh("content call --uri content://media --method scan_volume --arg external_primary")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/" + SONG)
    small()
    f.fresh()


def descs(nodes):
    return " / ".join(n.desc for n in nodes if n.desc)[:900]


def look_at(name):
    n = seen(name)
    say("INFO", "%s, icons and labels: %s" % (name, descs(n)))
    return n


def into_room(p, name, here):
    """The lobby, by the room's name along the top."""
    p.goal("lobby to " + name)
    n = ui()
    for _ in range(12):
        if find(name, n, True):
            break
        f.swipe_names(n)
        p.count("swipe the names")
        time.sleep(2)
        n = ui()
    if not p.tap(name, n, True, wait=4):
        p.doubt("the lobby does not show the word " + name)
    n = look_at("the lobby's " + name)
    for w in ("Type my words", "Just watch", "Start one", "New", "Open"):
        if find(w, n, True):
            p.tap(w, n, True, wait=10)
            break
    ok = check(here(), "%s: %s opens (front: %s)" % (p.who, name, front()))
    time.sleep(4)
    look_at(name + " as it first opens")
    return ok


def song(p):
    p.goal("my own song")
    n = ui()
    for w in ("A song", "Song", "My song"):
        if find(w, n):
            p.tap(w, n, wait=6)
            break
    else:
        p.doubt("nothing in MusicScape says song")
        return
    shot("the song picker")
    for k in range(6):
        if not sp.picker():
            break
        n = j.ui()
        hit = find(SONG, [x for x in n if not x.desc.startswith("Preview")])
        if hit:
            p.count(SONG)
            tap_xy(hit.cx, hit.cy)
            time.sleep(8)
        elif find("Show roots", n):
            if k == 0:
                p.doubt("the picker opens on Recent, empty")
            p.tap("Show roots", n, wait=4)
            n = j.ui()
            shot("the picker's drawer")
            say("INFO", "the drawer says: " + " / ".join(x.text for x in n if x.text))
            p.tap("Downloads", n, wait=5) or p.tap("sdk", n, wait=5) or back()
            if not find(SONG, [x for x in j.ui() if not x.desc.startswith("Preview")]):   # a small phone: the third file is below the edge
                swipe(j.size()[0] // 2, int(j.size()[1] * .8), j.size()[0] // 2, int(j.size()[1] * .45), 400)
                p.count("swipe")
                time.sleep(2)
    check(music(), "%s: back in MusicScape after the song (front: %s)" % (p.who, front()))
    n = look_at("my song is on")
    say("INFO", "moving with my song: %.2f %%" % sp.shows_moving())


def pick_look(p, here, tries=3, box=(.8, .97)):
    """A few pictures of the strip tapped, as one does until one pleases."""
    p.goal("a look I like")
    w, h = j.size_now
    names = []
    for k in range(tries):
        n = ui()
        row = [c for c in n if c.click and c.desc and h * box[0] < c.cy < h * box[1]
               and 40 < c.cx < w - 40]
        if not row:
            p.doubt("no picture of a look in reach")
            shot("no looks")
            break
        c = row[min(1 + k, len(row) - 1)]
        p.count(c.desc[:24])
        tap_xy(c.cx, c.cy)
        time.sleep(6)
        names.append(c.desc[:24])
        look_at("look %d" % (k + 1))
        if not here():
            check(False, "%s: still in the room after picking a look (front: %s)" % (p.who, front()))
            break
    say("INFO", "looks tried: " + ", ".join(names))
    say("INFO", "it moves: %.2f %%" % sp.shows_moving())


def into_studio(p):
    p.goal("into Studio")
    n = ui()
    if not (p.tap("Use in Studio", n, wait=5) or p.tap("Send to Studio", n, wait=5)):
        p.doubt("nothing in the room says Studio")
        return False
    if not studio():
        n = look_at("on the way to Studio")
        if find("Which project", n) or find("New project", n):
            p.tap("New project", n, wait=12)
    for k in range(8):                              # the question still slides in when this emulator takes the first tap
        if studio():
            break
        n = j.ui()
        hit = find("New project", n) if k % 2 else None
        if hit:
            say("INFO", "the question is still up: tapped again")
            tap_xy(hit.cx, hit.cy)
        time.sleep(6)
    if not studio():
        look_at("where that led")
    time.sleep(5)
    if not check(studio(), "%s: Studio is open (front: %s)" % (p.who, front())):
        return False
    n = look_at("in Studio")
    if p.tap("Play", n, wait=2):
        say("INFO", "%s: Studio played, the picture changes %.2f %%" % (p.who, sp.shows_moving()))
        shot("Studio playing")
    return True


def share(p, after=("Export",)):
    """Whatever the room offers to get it out, until Android's share sheet or a finished file."""
    p.goal("share it")
    n = ui()
    for w in ("Share", "Export"):
        if find(w, n):
            p.tap(w, n, wait=5)
            break
    else:
        p.doubt("nothing in view says Share or Export")
        return
    n = j.ui() or ui()
    say("INFO", "export offers: " + " / ".join(x.text for x in n if x.text)[:700])
    shot("the export")
    for w in after:
        hit = [x for x in n if x.click and w.lower() in (x.text.lower(), x.desc.lower()) and x.cy > j.size_now[1] * .2]
        if hit:                                     # the sheet's own button, not its heading or the icon behind it
            p.count(w + " (the sheet's)")
            tap_xy(hit[0].cx, hit[0].cy)
            time.sleep(6)
            break
    for k in range(20):
        if sp.sharing():
            break
        n = j.ui() or ui()
        words = " / ".join(x.text for x in n if x.text)
        if any(find(w, n) for w in ("Exported", "Watch", "Show in Library")):
            say("INFO", "after the export: " + words[:500])
            shot("after the export")
            if find("Share", n):
                p.tap("Share", n, wait=6)
            break
        time.sleep(1)
    shot("sharing")
    if not check(sp.sharing(), "%s: Android's share sheet opens (front: %s)" % (p.who, front())):
        p.doubt("it was made, and nothing offers to send it")


def words(p, mine):
    p.goal("my own words")
    n = ui()
    boxes = [c for c in n if "EditText" in c.cls]
    if not boxes:
        p.doubt("no box to type in")
        return
    say("INFO", "the box says: " + boxes[0].text)
    p.at(boxes[0].cx, boxes[0].cy, "the words", wait=3)
    shot("the words box, tapped")
    for ch in mine:                                 # as a person types; all at once, the slow keyboard drops and doubles letters
        sh("input text " + ch)
        time.sleep(5)
    p.count("type")
    now, was = "", None
    for _ in range(12):                             # the slow emulator takes the keys one at a time
        time.sleep(4)
        boxes = [c for c in ui() if "EditText" in c.cls]
        was, now = now, boxes[0].text if boxes else ""
        if now and now == was and len(now) >= len(mine):
            break
    look_at("typed")
    say("INFO", "the box now says: " + now)
    check(now.strip().upper() == mine, "%s: the words are mine alone (\"%s\")" % (p.who, now))
    if "mInputShown=true" in sh("dumpsys input_method"):
        back()
        p.count("Back (keyboard)")
        time.sleep(2)
    look_at("my words, keyboard gone")


def journey(who, name, here, steps):
    p = Person(who)
    fresh()
    f.to_lobby(p)
    if into_room(p, name, here):
        for s in steps:
            s(p)
    p.done()
    crashes(who)


def music_look(p): pick_look(p, music)
def title_look(p): pick_look(p, title, box=(.42, .84))


def video_from_studio(p):
    if not studio():
        return
    p.goal("a video to post")
    n = ui()
    for w in ("Export",):
        p.tap(w, n, wait=6)
    n = look_at("Studio's export")
    for w in ("Export now", "Export"):
        if find(w, n, True):
            p.tap(w, n, True, wait=15)
            break
    for k in range(30):
        n = ui()
        if find("Share", n) or find("Watch", n):
            break
        time.sleep(6)
    look_at("after Studio's export")


def walk_music_artist(): journey("artist", "MUSICSCAPE", music, [song, music_look, into_studio])


def walk_music_pro():
    def out(p):
        p.goal("share it")
        n = ui()
        if not (find("Export", n) or find("Share", n)):
            p.doubt("nothing in MusicScape says Export or Share")
    journey("pro", "MUSICSCAPE", music, [song, music_look, out, into_studio, video_from_studio])


def walk_title_artist(): journey("artist", "TITLESCREEN", title, [lambda p: words(p, "HELLO"), title_look, share])
def walk_title_pro(): journey("pro", "TITLESCREEN", title, [title_look, lambda p: words(p, "SUMMER"), into_studio])


def mash(name, here):
    p = Person("toddler")
    fresh()
    f.to_lobby(p)
    if not into_room(p, name, here):
        return
    p.goal("mash")
    w, h = j.size_now
    random.seed(7)
    for k in range(45):
        x, y = random.randint(20, w - 20), random.randint(int(h * .06), int(h * .93))
        if k % 6 == 5:
            swipe(x, y, random.randint(20, w - 20), random.randint(int(h * .1), int(h * .9)), 220)
        else:
            tap_xy(x, y)
        if k % 9 == 8:
            time.sleep(1)
            shot("mash %d" % k)
            if crashes("mash %d" % k):
                return
            if j.PKG not in front():
                say("INFO", "toddler: out of the app after %d touches: %s" % (k + 1, front()))
                back()
                time.sleep(2)
    look_at("after the mashing")
    say("INFO", "toddler ends in " + front())
    p.done()
    crashes("toddler")


def walk_music_toddler(): mash("MUSICSCAPE", music)
def walk_title_toddler(): mash("TITLESCREEN", title)


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        WALKS[sys.argv[1]]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
