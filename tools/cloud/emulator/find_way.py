"""Finding a thing again, the way people look: half a word, a slip, "last week", "drawings", a word that was said or written in it, a
name in Hebrew or Arabic, something now in Trash. From the lobby, counted in touches, and does the row say why it matched?

  python3 find_way.py    Emulator only, as root: it wipes the app and writes projects into it.
"""
import json
import os
import re
import sys
import time
import uuid

import lobfirst as lf
import jbout as j
from lobfirst import F, Person, fresh, lobby, to_lobby, ui
from house import DATA, door as open_door, drawing
from libmess import door, row

sh, check, find, tap_xy, shot, say = j.sh, j.check, j.find, j.tap_xy, j.shot, j.say
DAY = 86400000
PROJECTS = DATA + "/files/faditor/projects"


def furnish():
    """Projects as the app writes them, with a title, spoken words and a day of their own; a drawing and a note in the folder."""
    open_door("-e room studio --es seed_test 'TEST seed'")
    time.sleep(12)
    j.key("KEYCODE_HOME")
    time.sleep(8)
    sh("am force-stop " + j.PKG)
    at = next((l for l in sh("grep -l 'TEST seed' %s/*/project.json" % PROJECTS).split() if l.startswith("/")), "")
    seed = json.loads(sh("cat " + at) or "{}") if at else {}
    if not check("timeline" in seed, "the app wrote a project to start from"):
        j.finish()
    now = int(sh("date +%s").strip()) * 1000
    who = sh("stat -c %U " + PROJECTS).strip()
    for n, (name, days, title, said) in enumerate([
            ("House tour", 7, "Grand opening Saturday", "Welcome back everybody and mind the step we carried the old piano upstairs in one go"),
            ("Beach day", 0, None, None), ("Winter film", 200, None, None),
            ("הבית הלבן", 40, None, None), ("أغنية المدينة", 41, None, None)]):
        o = json.loads(json.dumps(seed))
        o["id"], o["name"], o["lastModified"], o["createdAt"] = str(uuid.UUID(int=500 + n)), name, now - days * DAY, now - days * DAY
        o.pop("joyFolder", None)
        if title:
            o["timeline"]["textOverlays"] = [{"id": "t1", "text": title, "colorInt": -1, "centerX": .5, "centerY": .5, "sizeFraction": .1}]
        if said:
            clip = o["timeline"]["clips"][0]
            step = max(2, int(clip.get("outPointMs", 2000)) // (len(said.split()) + 1))
            clip["transcripts"] = [{"id": "said", "label": "Transcript", "engine": "vosk", "words": [
                {"t": w, "s": k * step, "e": k * step + step - 1} for k, w in enumerate(said.split())]}]
            clip["activeTranscript"] = 0
        d = "%s/%s" % (PROJECTS, o["id"])
        with open("/tmp/p.json", "w", encoding="utf-8") as f:
            f.write(json.dumps(o, ensure_ascii=False))
        sh("mkdir -p %s" % d)
        j.adb("push", "/tmp/p.json", d + "/project.json")
        sh("chown -R %s:%s %s; restorecon -R %s; touch -d @%d %s/project.json" % (who, who, d, d, (now - days * DAY) // 1000, d))
    sh("rm -rf '%s'" % at.rsplit("/", 1)[0])
    with open("/tmp/d.joybrush", "wb") as f:
        f.write(drawing(7))
    j.adb("push", "/tmp/d.joybrush", F + "/Dragon.joybrush")
    sh("rm -f '%s/TEST seed'*" % F)
    sh("printf '# Piano notes\\nleft hand first\\n' > '%s/Piano notes.md'" % F)
    lf.restart()
    lobby()
    time.sleep(12)


def library(q, want, wrong=(), what=""):
    n, names = door(q)
    ok = n is not None and all(w in names for w in want) and not any(w in names for w in wrong) and (bool(want) or n == 0)
    check(ok, "Library: %s \"%s\" finds %s (%s:%s)" % (what, q, " and ".join(want) or "nothing", n, names.strip()[:150]))


def palette(q, want, why=None, what="", first=True):
    """The lobby's own search: one touch opens it, the words, one touch on the row."""
    lobby()
    n = find("Search everything", ui())
    if not check(bool(n), "lobby: the magnifier is there"):
        return None
    tap_xy(n.cx, n.cy)
    time.sleep(3)
    sh("input text '%s'" % q.replace(" ", "%s"))
    time.sleep(4)
    nodes = ui()
    shot("lobby " + q)
    rows = [m for m in nodes if m.click and re.search(r", [^,]+$", m.desc) and not m.desc.startswith("Find a room")]
    says = [m.desc for m in rows]
    hit = next((m for m in rows if want in m.desc), None)
    check(bool(hit) and (not first or says[0] == hit.desc), "lobby: %s \"%s\" finds %s%s (%s)" % (what, q, want, " first" if first else "", says[:4]))
    if why:
        check(bool(hit) and why in hit.desc, "lobby: \"%s\" says why: %s (%s)" % (q, why, hit.desc if hit else "not found"))
    return hit


def walk():
    p = Person("finder")
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    fresh()
    to_lobby(p)
    furnish()
    # in the Library
    library("hou", ["House tour"], ["Beach"], "half a word")
    library("huose", ["House tour"], ["Beach"], "a slip")
    library("last week", ["House tour"], ["Winter", "Beach"], "a day")
    library("today", ["Beach day", "Dragon"], ["House", "Winter"], "a day")
    library("drawings", ["Dragon"], ["House"], "a kind")
    library("projects", ["House tour", "Beach day", "Winter film"], ["Dragon"], "a kind")
    library("piano", ["House tour", "Piano notes"], ["Beach"], "a spoken word")
    shot("library spoken")
    check(bool(find("the old piano upstairs", ui())), "Library: the card says what was said")
    library("grand opening", ["House tour"], ["Beach"], "words on the picture")
    check(bool(find("Grand opening Saturday", ui())), "Library: the card says what its title says")
    library("הבית", ["הבית הלבן"], ["House"], "Hebrew")
    library("הַבַּיִת", ["הבית הלבן"], ["House"], "Hebrew with its points")
    library("اغنيه", ["أغنية المدينة"], ["House"], "Arabic as it is typed")
    library("zebra", [], what="nothing there:")
    # from the lobby: a touch, the words, a touch
    palette("hou", "House tour", what="half a word")
    palette("huose", "House tour", what="a slip", first=False)
    palette("drawings", "Dragon", what="a kind", first=False)
    palette("last week", "House tour", what="a day")
    hit = palette("piano", "House tour", "the old piano upstairs", "a spoken word", first=False)
    if hit:
        tap_xy(hit.cx, hit.cy)
        time.sleep(9)
        shot("opened from the lobby")
        check("FaditorEditorActivity" in j.front(), "lobby: two touches and the word open the project (%s)" % j.front())
    palette("grand", "House tour", "Grand opening Saturday", "a word on the picture")
    # on to the Library with the same words
    palette("house", "House tour")
    n = find("Search the Library for", ui())
    if check(bool(n), "lobby: the Library is offered for the same words"):
        tap_xy(n.cx, n.cy)
        time.sleep(7)
        shot("carried over")
        n = ui()
        check(bool(find("House tour", n)) and not find("Winter film", n), "Library: comes already searched for those words")
    # deleted
    door("Piano notes", sheet=True)
    row("Move to Trash")
    time.sleep(1.5)
    row("again to move")
    time.sleep(5)
    left = sh("ls '%s'" % F)
    check("Piano notes" not in left, "a note goes to Trash (%s)" % left.split("\n"))
    lf.restart()
    door("piano notes")
    m = find("1 in Trash", ui(), True)
    shot("library deleted")
    if check(bool(m), "Library: a deleted thing is said to be in Trash"):
        tap_xy(m.cx, m.cy)
        time.sleep(4)
        shot("trash from the library")
        check(bool(find("Piano notes")), "Library: one touch shows it there")
    hit = palette("notes", "Piano notes", "In Trash", "a deleted thing", first=False)
    if hit:
        tap_xy(hit.cx, hit.cy)
        time.sleep(4)
        shot("trash from the lobby")
        check(bool(find("Piano notes")) and not find("Close search"), "lobby: it opens Trash at that thing")
    # behind the app lock
    prefs = DATA + "/shared_prefs/app_prefs.xml"
    j.adb("push", os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets/edge_media/emu_clip.mp4"), F + "/Camera 2026-11-01 10.10.10.mp4")
    lf.restart()
    lobby()
    time.sleep(8)
    palette("recordings", "Camera 2026", what="a recording, no lock", first=False)
    sh("am force-stop " + j.PKG)
    pin = prefs.replace("app_prefs", "pin__preferences")       # the app lock's own PIN, not the phone's
    sh("cp -p %s %s; echo '<map><string name=\"pin__saved_locked_password\">x</string></map>' > %s" % (prefs, pin, pin))
    sh("sed -i -e '/applock_enabled/d' -e '/applock_session_unlocked/d' -e 's#</map>#<boolean name=\"applock_enabled\" value=\"true\" /></map>#' " + prefs)
    lf.restart()
    lobby()
    time.sleep(8)
    for q, word in (("notes", "Piano notes"), ("recordings", "Camera 2026")):
        lobby()
        n = find("Search everything", ui())
        tap_xy(n.cx, n.cy)
        time.sleep(3)
        sh("input text " + q)
        time.sleep(5)
        nodes = ui()
        shot("locked " + q)
        check(bool(find("Search the Library for", nodes)) and not find(word, nodes), "locked: \"%s\" does not show %s before the lock is opened" % (q, word))
    j.crashes("finding")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        walk()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
