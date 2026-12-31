"""Studio's first five minutes on a fresh install: every touch to a first finished film, counted, as two people.

  python3 stfirst.py <walk>      walks: beginner, pro, picks, spot, steps, twomin. Needs adb, ffmpeg, $OUT, $PKG. Uses jbfirst.py's Person and jbout.py.

The film: two clips from the phone (one red, one blue), one trimmed, a title, a song, exported, shared. What each step did is
read from the saved project; what a stranger sees is on record as a picture and the words on it.
"""
import json
import re
import subprocess
import sys
import time

import jbout as j
from jbfirst import Person, fresh, seen, to_lobby
from jbout import adb, back, check, find, front, pixels, say, sh, shot, swipe, ui

_init = j.Node.__init__


def _with_id(self, n, parents):
    _init(self, n, parents)
    self.id = (n.get("resource-id") or "").split("/")[-1]


j.Node.__init__ = _with_id
W, H = 1080, 2220
EDITOR = "FaditorEditorActivity"
RED, BLUE = (200, 40, 40), (40, 70, 200)


MORE = ()       # further videos a walk asks for


def media():
    """Two phone videos and a song, as a stranger's phone has them."""
    def ff(*a):
        subprocess.run(["ffmpeg", "-v", "error", "-y", *a], check=True)
    for name, colour, secs in (("beach", "0xC82828", 5), ("dog", "0x2846C8", 4)) + MORE:
        ff("-f", "lavfi", "-i", "color=c=%s:s=360x640:r=30:d=%d" % (colour, secs), "-f", "lavfi", "-i", "sine=f=330:d=%d" % secs,
           "-vf", "drawbox=x='mod(t*80,320)':y=290:w=40:h=40:color=white:t=fill", "-c:v", "libx264", "-preset", "ultrafast",
           "-pix_fmt", "yuv420p", "-c:a", "aac", "/tmp/%s.mp4" % name)
    ff("-f", "lavfi", "-i", "sine=f=220:d=10", "-c:a", "aac", "/tmp/song.m4a")
    for f in ("song.m4a", "dog.mp4", "beach.mp4") + tuple(x[0] + ".mp4" for x in MORE):
        adb("push", "/tmp/" + f, "/sdcard/Download/" + f)
        sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/" + f)


def project():
    """The project saved last, or {}. The editor saves about 3 s after an edit."""
    time.sleep(7)
    base = "files/faditor/projects"
    for i in sh("run-as %s ls -t %s" % (j.PKG, base)).split()[:1]:
        try:
            return json.loads(adb("exec-out", "run-as", j.PKG, "cat", "%s/%s/project.json" % (base, i), raw=True).decode())
        except ValueError:
            pass
    return {}


def describe():
    t = project().get("timeline", {})
    say("INFO", "saved: film [%s], titles [%s], sounds [%s]" % (
        ", ".join("%s %d-%d" % (c.get("displayName") or "gap", c["inPointMs"], c["outPointMs"]) for c in t.get("clips", [])),
        ", ".join("%s %s-%s" % (x.get("text"), x.get("startMs"), x.get("endMs")) for x in t.get("textOverlays", [])),
        ", ".join("%s at %s" % (a.get("displayName") or a.get("label"), a.get("offsetMs")) for a in t.get("audioClips", []))))
    return t


def spans():
    return [(c["inPointMs"], c["outPointMs"]) for c in describe().get("clips", [])]


def by_id(rid, nodes=None):
    for n in nodes if nodes is not None else ui():
        if n.id == rid and n.b[2] - n.b[0] > 20:
            return n
    return None


def tool(p, rid, words):
    """A tool of the bottom row, swiped to like a person who does not know the row; the swipes count."""
    j.swipe(200, 2150, 1000, 2150, 200)      # the row starts at its beginning, as it does when the hand comes back to it
    j.swipe(200, 2150, 1000, 2150, 200)
    time.sleep(1)
    for i in range(8):
        n = by_id(rid)
        if n and n.b[0] >= 0 and n.b[2] <= W and n.b[2] - n.b[0] >= 90:
            if i:
                p.doubt("%s is not on the screen: %d swipe(s) along the bottom row to find it" % (words, i))
            time.sleep(6)      # reading the screen brings a system bar up over the row for some seconds
            p.at(n.cx, 2150, words, wait=4)
            return True
        p.count("swipe the tools")
        swipe(900, 2150, 420, 2150, 500)
        time.sleep(2)
    p.doubt("%s was not found in the bottom row" % words)
    return False


def pick(p, names, wait=8):
    """In Android's own file picker."""
    n = seen("the file picker")
    if not find(names[0], n):
        p.doubt("the picker opens without the file in sight")
        p.tap("Show roots", n)
        p.tap("Downloads", wait=3)
        n = seen("the file picker, Downloads")
    first = find(names[0], n)
    if not first:
        say("FAIL", "%s: %s is not in the picker" % (p.who, names[0]))
        return False
    if len(names) == 1:
        p.at(first.cx, first.cy, names[0], wait=wait)
        return True
    p.count("hold " + names[0])
    swipe(first.cx, first.cy, first.cx, first.cy, 900)
    time.sleep(2)
    for x in names[1:]:
        p.tap(x)
    seen("the picker, several chosen")
    return p.tap("Open", exact=True, wait=5) or p.tap("Select", exact=True, wait=5)


def wait_editor(secs=60):
    end = time.time() + secs
    while time.time() < end:
        if EDITOR in front() and by_id("btn_play_pause"):
            time.sleep(5)
            return True
        time.sleep(2)
    return False


def coach(p):
    n = find("Got it", exact=True)
    if n:
        p.at(n.cx, n.cy, "Got it")


def close_drawer(p):
    n = find("Close", exact=True)
    if n:
        p.at(n.cx, n.cy, "Close", wait=3)


def film_edge(rgb):
    """x, y of the first column on the timeline that has this clip's colour, on the row that shows most of it."""
    t = by_id("editor_timeline_view")
    if not t:
        return None
    w, h, d = pixels()
    best = None
    for y in range(t.b[1] + 30, min(t.b[3], h) - 10, 12):
        xs = [x for x in range(4, w - 4, 4) if sum(abs(d[(y * w + x) * 4 + k] - rgb[k]) for k in range(3)) < 90]
        if len(xs) > 8 and (not best or len(xs) > best[0]):
            best = (len(xs), xs[0], y)
    return best and best[1:]


def new_film(p, names):
    p.goal("start a film with %d clip(s)" % len(names))
    seen("lobby as it opens")
    if not (p.tap("Start one", wait=5) or p.tap("New", exact=True, wait=5)):
        p.doubt("nothing in the lobby starts a film")
        j.finish()
    seen("the new project sheet")
    p.tap("Browse device", wait=6)
    if not pick(p, names):
        j.finish()
    if len(names) > 1:
        seen("after picking several")
        p.tap("Create", exact=True, wait=8)
    if not check(wait_editor(), "%s: the editor opens" % p.who):
        shot("no_editor")
        j.finish()
    n = seen("the editor as it opens")
    row = [x for x in n if x.id.startswith("tool_") and not x.id.endswith(("_icon", "_label"))
           and x.b[2] - x.b[0] >= 90 and x.b[2] <= W]
    say("INFO", "%s: tools in sight: %s" % (p.who, ", ".join(x.id[5:] for x in sorted(row, key=lambda x: x.b[0]))))
    describe()


def add_clip(p, name):
    p.goal("bring in the second clip")
    if not tool(p, "tool_add_asset", "Add"):
        return
    seen("the Add sheet")
    p.tap("Video clip", wait=4)
    n = seen("after Video clip")
    if find("Browse files", n):
        p.doubt("an empty window stands between Add and the phone's videos")
        p.tap("Browse files", n, wait=6)
    pick(p, [name])
    n = seen("after picking the second clip")
    for _ in range(4):       # Joybot moves beside a question, and the screen cannot be read while something moves
        if find("Transcribe this video", n) or by_id("btn_play_pause", n):
            break
        time.sleep(2)
        n = ui()
    if find("Transcribe this video", n):
        no = find("Not now", n, True)
        p.doubt("a question about transcribing comes up" + ("" if no else "; only OK answers it"))
        p.tap("Not now" if no else "OK", n, exact=True, wait=3)
    got = [c.get("displayName", "") for c in describe().get("clips", [])]
    check(len(got) == 2, "%s: the film holds two clips: %s" % (p.who, got))
    if len(got) == 2 and name in got[0]:
        p.doubt("the second clip went in FRONT of the first")
    seen("two clips")
    w, h, d = pixels()
    o = (int(h * .55) * w + w // 5) * 4       # beside the running square; the playhead is on the new clip
    c = tuple(d[o:o + 3])
    check(sum(abs(c[k] - BLUE[k]) for k in range(3)) < 120, "%s: the picture shows the clip under the playhead (colour %s)" % (p.who, c))


def trim(p, rgb):
    p.goal("trim a clip")
    before = spans()
    for n in range(3):
        e = film_edge(rgb)
        if not e:
            say("INFO", "the clip is not in sight on the timeline")
            break
        p.count("drag its front")
        swipe(e[0] + 8, e[1], e[0] + 170, e[1], 1500)
        time.sleep(2)
        seen("after dragging the front %d" % (n + 1))
        after = spans()
        if after != before:
            check(True, "%s: trimmed: %s to %s" % (p.who, before, after))
            return
        p.doubt("dragging the clip's front did not trim it; the clip has to be tapped first")
        p.at(e[0] + 200, e[1], "tap the clip", wait=3)
    check(False, "%s: the clip was trimmed" % p.who)


def title(p, words):
    p.goal("add a title")
    if not tool(p, "tool_text", "Text"):
        return
    time.sleep(4)
    seen("after Text")
    p.count("type")
    sh("input text '%s'" % words.replace(" ", "%s"))
    time.sleep(3)
    seen("typed")
    p.count("Back")
    back()
    seen("after Back")
    coach(p)
    t = describe()
    check(any(x.get("text") == words for x in t.get("textOverlays", [])), "%s: the title says '%s', and is saved" % (p.who, words))
    say("INFO", "%s: the title starts at %s ms" % (p.who, [x.get("startMs") for x in t.get("textOverlays", [])]))
    close_drawer(p)
    seen("title done")


def music(p):
    p.goal("add music")
    if not tool(p, "tool_add_asset", "Add"):
        return
    n = seen("the Add sheet, looking for music")
    if not find("Add media", n):       # the emulator can lose a tap while a title's drawer draws its previews; not the person's
        t = by_id("tool_add_asset")
        if t:
            time.sleep(6)
            j.tap_xy(t.cx, 2150)
            time.sleep(4)
        n = seen("the Add sheet, asked for again")
    if not find("Music or sound", n):
        p.doubt("nothing in the Add sheet says music")
    if not p.tap("Music or sound", n, wait=6):
        a = find("Audio", n, True)
        if a:
            p.at(a.cx, a.cy, "Audio", wait=6)
        else:
            say("FAIL", "%s: no Audio row in sight" % p.who)
    if find("Browse device", seen("the sound chooser")):   # the chooser: the phone's files are one choice in it
        p.tap("Browse device", wait=6)
    pick(p, ["song"])
    n = seen("after picking the song")
    if find("Analyse audio waveforms", n):
        p.doubt("a technical question about waveforms that cannot be closed")
        p.tap("Right away", n, exact=True, wait=4)
    coach(p)
    t = describe()
    check(bool(t.get("audioClips")), "%s: the song is in the film" % p.who)
    if any("Blank" in (c.get("displayName") or "") for c in t.get("clips", [])):
        p.doubt("the song is longer than the film, so black was added to the film's end until the song stops")
    seen("song in")
    close_drawer(p)
    seen("the sound drawer closed")


def export(p):
    p.goal("export")
    for i in range(6):
        if find("Export", exact=True):
            break
        if i < 3:           # a closing drawer still counts as on screen for a moment
            time.sleep(3)
            continue
        p.count("Back")
        back()
    if not p.tap("Export", exact=True, wait=5):
        say("FAIL", "%s: no Export in sight" % p.who)
        return False
    seen("the export sheet")
    if not p.tap("Export now", wait=5):
        for _ in range(4):
            p.count("scroll the sheet")
            swipe(540, 1600, 540, 700, 400)
            time.sleep(2)
            if p.tap("Export now", wait=5):
                p.doubt("the export button is below the fold")
                break
    seen("exporting")
    end = time.time() + 1000
    while time.time() < end:
        if find("Export complete", ui(1)):
            break
        time.sleep(4)
    n = seen("export finished")
    return check(bool(find("Export complete", n)), "%s: the film is exported" % p.who)


def share(p):
    p.goal("share it")
    n = ui()
    if not p.tap("Share", n, exact=True, wait=6):
        p.doubt("the finished screen has no Share")
        if not (p.tap("Show in Library", n, wait=8) or p.tap("Watch", n, wait=8)):
            p.doubt("the notice with Show in Library has gone by itself")
            if not p.tap("Done", exact=True, wait=6):
                p.count("Back")
                back()
            n = seen("after Done")
            if not find("New project", n):
                p.tap("Library", n, wait=6)
            elif find("Projects", n):
                p.doubt("the Library opens on Projects, where the finished film is not")
                p.tap("All", n, exact=True, wait=4)
        n = seen("in the Library")
        cards = [x for x in n if x.long and x.b[3] - x.b[1] > 150]
        card = next((x for x in cards if "Export" in (x.desc or "")), None)
        if card:
            p.count("hold the film's card")
            swipe(card.cx, card.cy, card.cx, card.cy, 1000)
            time.sleep(4)
            n = seen("the card held")
            if not p.tap("Share", n, exact=True, wait=6):
                p.count("scroll")
                swipe(540, 1800, 540, 900, 400)
                time.sleep(2)
                p.tap("Share", exact=True, wait=6)
    seen("share sheet")
    f = front()
    check(j.PKG not in f or "Chooser" in f or "Resolver" in f, "%s: Android's share sheet is up (front: %s)" % (p.who, f))


def person(who):
    """A Person whose touches after the lobby are added up in p.sums."""
    p = Person(who)
    p.sums = []
    plain = p.done

    def done():
        if p.log and not p.name.endswith("lobby"):
            p.sums.append(p.n)
        plain()
    p.done = done
    fresh()
    media()
    to_lobby(p)
    return p


def total(p):
    p.done()
    say("INFO", "%s: %d touches from the lobby to a shared film" % (p.who, sum(p.sums)))


def walk_beginner():
    """Someone who has never cut a film: one clip, then another, trims the front, types a title, wants a song under it."""
    p = person("beginner")
    new_film(p, ["beach"])
    add_clip(p, "dog.mp4")
    trim(p, BLUE)
    title(p, "My day")
    music(p)
    if export(p):
        share(p)
    total(p)


def walk_pro():
    """Someone from another editor: both clips at once, a cut at the playhead, the offcut deleted, title, song, out."""
    p = person("pro")
    new_film(p, ["beach", "dog"])
    p.goal("cut at the playhead and drop the offcut")
    t = by_id("editor_timeline_view")
    y = (t.b[1] + t.b[3]) // 2
    p.count("scrub")
    swipe(700, y, 400, y, 1200)
    time.sleep(3)
    seen("scrubbed")
    tool(p, "tool_split", "Split")
    seen("after Split")
    a = len(spans())
    check(a == 3, "pro: Split made two of one (%d clips)" % a)
    tool(p, "tool_delete", "Delete")
    seen("after Delete")
    a = len(spans())
    check(a == 2, "pro: Delete took the offcut (%d clips)" % a)
    title(p, "Take one")
    music(p)
    if export(p):
        share(p)
    total(p)


def note_button(name, secs=8):
    """Where the button of the note that is up is, found in the view tree: Joybot moves on it, so the screen cannot be read."""
    import viewtree
    end = time.time() + secs
    while time.time() < end:
        # The app's own log says where a note's button is (debug builds): quicker than the view tree on a busy emulator.
        said = re.findall(r"JoyBanner.*pill '([^']*the film)' at (\d+),(\d+)", sh("logcat -d -s JoyBanner"))
        if said and name == "note_tune":
            say("INFO", "[%s] the note's button '%s' at %s,%s" % (name, said[-1][0], said[-1][1], said[-1][2]))
            shot(name)
            return int(said[-1][1]), int(said[-1][2])
        open("/tmp/top.txt", "w", encoding="utf-8").write(sh("dumpsys activity top"))
        vs = [v for v in viewtree.views("/tmp/top.txt") if v["vis"]]
        at = next((i for i, v in enumerate(vs) if v["id"] == "dialogkit_banner"), None)
        if at is not None:
            time.sleep(.5)      # it slides in: read it again where it rests
            open("/tmp/top.txt", "w", encoding="utf-8").write(sh("dumpsys activity top"))
            vs = [v for v in viewtree.views("/tmp/top.txt") if v["vis"]]
            at = next((i for i, v in enumerate(vs) if v["id"] == "dialogkit_banner"), None)
            if at is None:      # that was an older one on its way out
                continue
            mine = []           # the note's own views only, not what comes after it in the tree
            for v in vs[at + 1:]:
                if v["depth"] <= vs[at]["depth"]:
                    break
                mine.append(v)
            b = next((v["box"] for v in mine if v["cls"].endswith("Button") and v["box"][2] > v["box"][0]), None)
            say("INFO", "[%s] the note %s, its button %s" % (name, vs[at]["box"], b))
            if b:
                shot(name)
                return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
        time.sleep(.3)
    shot(name + "_not_found")
    return None


def film():
    t = describe()
    return [c.get("displayName") or "" for c in t.get("clips", [])], t


def undo():
    n = by_id("btn_undo")
    if check(bool(n), "Undo is in sight"):
        j.tap_xy(n.cx, n.cy)
        time.sleep(3)


def scrub(to_end=False):
    """The person drags the timeline until the playhead is at the start (or the end) of the film."""
    v = by_id("editor_timeline_view")
    if not check(bool(v), "the timeline is in sight"):
        return
    y = v.b[1] + int((v.b[3] - v.b[1]) * .5)
    a, b = (900, 180) if to_end else (180, 900)
    for _ in range(6):
        swipe(a, y, b, y, 350)
        time.sleep(1.5)
    shot("scrubbed_to_the_" + ("end" if to_end else "start"))


def add_video(p, names, ask=False):
    """Add, Video clip, the phone's own picker; "Not now" to the question about words."""
    if not tool(p, "tool_add_asset", "Add"):
        return False
    p.tap("Video clip", wait=4)
    n = ui()
    if find("Browse files", n):
        p.tap("Browse files", n, wait=6)
    if not pick(p, names):
        return False
    no = None
    if len(names) == 1:
        for _ in range(6):
            no = find("Not now", ui(), True)
            if no:
                break
            time.sleep(2)
        if ask:
            check(bool(no), "the question about words comes first")
        if no:
            j.tap_xy(no.cx, no.cy)
    return True


def order(want, words):
    names, t = film()       # told apart by their lengths: not every clip carries a name
    got = ["Blank" if "Blank" in n else {5: "beach", 4: "dog", 3: "cat", 2: "fox", 14: "owl"}.get(round((c["outPointMs"] - c["inPointMs"]) / 1000), "?")
           for n, c in zip(names, t.get("clips", []))]
    check(got == want, "%s: %s" % (words, got))
    shot("film_" + "_".join(x[0] if x else "x" for x in got))


def walk_spot():
    """The owner's rule of 12-23: after the clip just added, until the person moves the playhead; Undo takes the spot along."""
    global MORE
    MORE = (("cat", "0x2FA84F", 3), ("fox", "0xE0B020", 2))
    p = person("spot")
    new_film(p, ["beach"])
    p.goal("three more clips, one after the other")
    for x in ("dog", "cat", "fox"):
        add_video(p, [x + ".mp4"])
    order(["beach", "dog", "cat", "fox"], "a new project, four clips, in the order they were added")
    undo()
    order(["beach", "dog", "cat"], "Undo took the last one out")
    add_video(p, ["fox.mp4"])
    order(["beach", "dog", "cat", "fox"], "add, undo, add: at the end again")
    p.goal("clips at the start")
    scrub()
    add_video(p, ["dog.mp4"])
    order(["dog", "beach", "dog", "cat", "fox"], "scrubbed to the start: the clip goes first")
    if tool(p, "tool_add_asset", "Add"):
        if not p.tap("Black clip", wait=3):
            swipe(540, 1900, 540, 900, 500)
            time.sleep(2)
            p.tap("Black clip", wait=3)
        shot("black_clip_length")
        p.tap("OK", exact=True, wait=3)
    order(["dog", "Blank", "beach", "dog", "cat", "fox"], "the black clip goes right after it")
    add_video(p, ["cat.mp4", "fox.mp4"])
    order(["dog", "Blank", "cat", "fox", "beach", "dog", "cat", "fox"], "two at once go after that, in the order picked")
    p.done()


def clock():
    for _ in range(4):
        n = by_id("time_current") or next((x for x in ui() if x.id == "time_current"), None)
        if n:
            return n.text or n.desc or ""
        time.sleep(1)
    return "?"


def step(p, want, words):
    """What the film is after one step, where the playhead stands, and a picture to look at."""
    order(want, words)
    say("INFO", "%s: the clock says %s" % (words, clock()))
    shot("look_" + re.sub(r"[^a-z0-9]+", "_", words.lower())[:40])


def walk_steps():
    """The rule for a new clip in steps the size of a hand's: add one, look, add another, move the playhead, add another."""
    global MORE
    MORE = (("cat", "0x2FA84F", 3), ("fox", "0xE0B020", 2), ("owl", "0x8040C0", 14))
    p = person("steps")
    new_film(p, ["beach"])
    shot("look_one_clip")       # not in a file yet: it is first saved with the first change
    p.goal("add one, look at it by playing it, add another")
    add_video(p, ["dog.mp4"])
    step(p, ["beach", "dog"], "a second clip")
    n = by_id("btn_play_pause")
    p.at(n.cx, n.cy, "Play", wait=9)
    step(p, ["beach", "dog"], "played to the end")
    add_video(p, ["cat.mp4"])
    step(p, ["beach", "dog", "cat"], "after playing it the next one goes last")
    p.goal("look at the join, add another")
    v = by_id("editor_timeline_view")
    y = v.b[1] + int((v.b[3] - v.b[1]) * .5)
    p.count("a little back")
    swipe(500, y, 620, y, 700)
    time.sleep(3)
    step(p, ["beach", "dog", "cat"], "a little back, over the join")
    add_video(p, ["fox.mp4"])
    step(p, ["beach", "dog", "fox", "cat"], "the playhead just before the join, the new one goes into it")
    p.goal("and another straight after")
    add_video(p, ["fox.mp4"])
    step(p, ["beach", "dog", "fox", "fox", "cat"], "one more, nothing touched")
    p.goal("move the playhead by a tap, add another")
    scrub()
    # The film starts at the playhead, mid-screen; 3.5 s into the first clip of 5 s is past its middle, so after it.
    p.at(W // 2 + int(3.5 * 98), y, "tap the first clip", wait=3)
    step(p, ["beach", "dog", "fox", "fox", "cat"], "a tap late in the first clip")
    add_video(p, ["cat.mp4"])
    step(p, ["beach", "cat", "dog", "fox", "fox", "cat"], "the new one goes after the clip that was tapped")
    p.goal("Undo by hand, one at a time")
    undo()
    step(p, ["beach", "dog", "fox", "fox", "cat"], "one Undo")
    undo()
    step(p, ["beach", "dog", "fox", "cat"], "two Undos")
    add_video(p, ["cat.mp4"])
    step(p, ["beach", "cat", "dog", "fox", "cat"], "the tap still counts after Undo: beside the playhead")
    p.goal("add a long one in the middle, play its start to look at it, add another")
    undo()
    scrub()
    p.at(W // 2 + int(3.5 * 98), y, "tap the first clip", wait=3)
    add_video(p, ["owl.mp4"])
    step(p, ["beach", "owl", "dog", "fox", "cat"], "a long one in the middle")
    n = by_id("btn_play_pause")
    p.at(n.cx, n.cy, "Play", wait=1)
    p.at(n.cx, n.cy, "Pause", wait=2)
    step(p, ["beach", "owl", "dog", "fox", "cat"], "played its start")
    add_video(p, ["fox.mp4"])
    step(p, ["beach", "owl", "fox", "dog", "fox", "cat"], "looked at by playing it, the next one still goes after it")
    p.done()


def walk_picks():
    """STF-a, the owner's two picks: a clip added at the start can be moved to the end; a long song can be ended with the film."""
    p = person("picks")
    new_film(p, ["beach"])
    p.goal("a second clip with the playhead at the start")
    scrub()         # a new film counts as "just added", so the person moves the playhead first
    if add_video(p, ["dog.mp4"], ask=True):
        at = note_button("note_added_before")
        names, _ = [], None
        if check(bool(at), "the note has a button"):
            names, _ = film()       # takes longer than the note stays: the clip is in front, as the rule says
            check(len(names) == 2 and "dog" in names[0], "the new clip went first: %s" % names)
            undo()                  # and again, for the button this time
            scrub()
            add_video(p, ["dog.mp4"])
            at = note_button("note_added_before_2")
            if check(bool(at), "the note has a button the second time"):
                j.tap_xy(*at)
                time.sleep(2)
                shot("moved_to_the_end")
                names, _ = film()
                check(len(names) == 2 and "dog" in names[1], "Move it to the end: %s" % names)
                undo()
                names, _ = film()
                check(len(names) == 2 and "dog" in names[0], "one Undo puts it back in front: %s" % names)
    p.goal("a song longer than the film")
    if tool(p, "tool_add_asset", "Add"):
        p.tap("Music or sound", wait=3)
        p.tap("Browse device", wait=6)
        pick(p, ["song"], wait=1)       # the note stays 8 s
        at = note_button("note_song", 20)
        if not check(bool(at), "the song's note has a button"):
            describe()
        else:
            j.tap_xy(*at)
            time.sleep(2)
            shot("song_ended_with_the_film")
            names, t = film()
            a = (t.get("audioClips") or [{}])[0]
            say("INFO", "the song: %s" % {k: a.get(k) for k in ("inPointMs", "outPointMs", "offsetMs", "sourceDurationMs", "volumeKeyframes")})
            length = sum(c["outPointMs"] - c["inPointMs"] for c in t.get("clips", []))
            check(not any("Blank" in x for x in names), "no black after the last clip: %s" % names)
            check(abs(a.get("offsetMs", 0) + a.get("outPointMs", 0) - a.get("inPointMs", 0) - length) < 60,
                  "the song ends with the film (%s and %s ms)" % (a.get("outPointMs"), length))
            check(a.get("sourceDurationMs", 0) > a.get("outPointMs", 0) + 500, "the rest of the song is still there, hidden")
            undo()
            names, t = film()
            a = (t.get("audioClips") or [{}])[0]
            check(any("Blank" in x for x in names) and a.get("outPointMs", 0) >= a.get("sourceDurationMs", 1) - 50,
                  "one Undo brings the whole song and the film's length back: %s, %s ms" % (names, a.get("outPointMs")))
            shot("song_whole_again")
    p.done()


TEN = [("%02d_%s" % (i + 1, n), c, 12) for i, (n, c) in enumerate((
    ("wake", "0xC82828"), ("bus", "0xD07020"), ("beach", "0xE0B020"), ("dog", "0x6FA030"), ("lunch", "0x2FA84F"),
    ("boat", "0x20A0A0"), ("sea", "0x2846C8"), ("cave", "0x5030A0"), ("fire", "0xA03090"), ("home", "0xD05080")))]


def order_of(t):
    """The film's clips by the seconds each one starts at and its name, and the film's length in ms."""
    at, out = 0, []
    for c in t.get("clips", []):
        out.append("%.1f %s" % (at / 1000, c.get("displayName") or c["sourceUri"].split("/")[-1][-24:]))
        at += (c["outPointMs"] - c["inPointMs"]) / (c.get("speedMultiplier") or 1)
    return out, at


def say_state(words):
    t = describe()
    o, ms = order_of(t)
    say("INFO", "%s: %.1f s; %s" % (words, ms / 1000, " | ".join(o)))
    return t, ms


def slide(p, px, what):
    """One thumb's flick along the film; to the left goes later."""
    v = by_id("editor_timeline_view")
    if not v:
        return
    y = v.b[1] + int((v.b[3] - v.b[1]) * .5)
    p.count(what)
    x = 860 if px > 0 else 220
    swipe(x, y, x - px, y, 160)
    time.sleep(2.5)


def walk_twomin():
    """A two-minute film from nothing, by one thumb, as the owner would: ten clips, a song, two titles and a voice."""
    global MORE
    MORE = tuple(TEN)
    p = person("thumb")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=f=220:d=150", "-c:a", "aac", "/tmp/tune.m4a"], check=True)
    adb("push", "/tmp/tune.m4a", "/sdcard/Download/tune.m4a")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/tune.m4a")
    names = [x[0] for x in TEN]
    p.goal("ten clips at once")
    seen("the lobby")
    if not (p.tap("Start one", wait=5) or p.tap("New", exact=True, wait=5)):
        j.finish()
    seen("the new project sheet")
    p.tap("Browse device", wait=6)
    n = seen("the file picker")
    if not find(names[0], n) and not find(names[-1], n):
        p.doubt("the picker opens without the clips in sight")
        p.tap("Show roots", n)
        p.tap("Downloads", wait=3)
    left, held = list(names), False
    for _ in range(10):
        n = ui()
        for x in list(left):
            m = find(x, n)
            if not m or m.cy > 2080:
                continue
            if not held:
                p.count("hold " + x)
                swipe(m.cx, m.cy, m.cx, m.cy, 900)
                held = True
                time.sleep(2)
                left.remove(x)
                break           # the list may have shifted: read it again
            p.at(m.cx, m.cy, x, wait=.6)
            left.remove(x)
        if not left:
            break
        if held and len(left) == len(names) - 1:
            continue
        p.count("slide the list")
        swipe(540, 1700, 540, 900, 500)
        time.sleep(2)
    say("INFO", "clips not found in the picker: %s" % left)
    seen("ten chosen")
    p.tap("Open", exact=True, wait=5) or p.tap("Select", exact=True, wait=5)
    seen("after picking ten")
    p.tap("Create", exact=True, wait=8)
    if not check(wait_editor(120), "thumb: the editor opens"):
        shot("no_editor")
        j.finish()
    seen("the editor as it opens")
    t, ms = say_state("ten clips")
    check(len(t.get("clips", [])) == 10, "thumb: ten clips are in the film (%d)" % len(t.get("clips", [])))

    title(p, "One good day")

    p.goal("a voice over the first clips")
    play = by_id("btn_play_pause")            # where Stop will be: the screen cannot be read while the mic pulses
    if tool(p, "tool_add_asset", "Add"):
        n = seen("the Add sheet, looking for a voice")
        if not find("Record voiceover", n):
            p.doubt("the Add sheet does not show a voice at once")
            p.count("slide the sheet")
            swipe(540, 1900, 540, 1000, 500)
            time.sleep(2)
        p.tap("Record voiceover", wait=4)
        n = seen("asked to record")
        for w in ("While using the app", "Only this time", "Allow"):
            b = next((x for x in n if x.text.strip().lower() == w.lower()), None)   # the question itself says "Allow" too
            if b:
                p.at(b.cx, b.cy, w, wait=3)
                say("INFO", "Android asked for the microphone")
                break
        time.sleep(4)
        shot("speaking")        # reading the words of a screen that moves takes a minute, all of it recorded
        stop = play or find("Stop")
        if stop:
            say("INFO", "Stop is at %s" % (stop.b,))
            time.sleep(6)
            p.at(stop.cx, stop.cy, "Stop", wait=4)
        else:
            p.doubt("nothing that can be read on the screen says how to stop the recording")
            time.sleep(6)
            tool(p, "tool_add_asset", "Add")
            n = seen("Add, while recording")
            p.tap("Stop", n, wait=4)
        seen("the voice recorded")
        t = describe()
        check(len(t.get("audioClips", [])) == 1, "thumb: the voice is in the film: %s" % [(a.get("displayName") or a.get("label"),
              a.get("offsetMs"), a.get("outPointMs", 0) - a.get("inPointMs", 0)) for a in t.get("audioClips", [])])
        close_drawer(p)
        coach(p)

    p.goal("a song under all of it")
    now = by_id("time_current")
    if now and now.text not in ("00:00", "0:00"):
        p.doubt("after the voice the playhead stands at its end (%s): a song added now would start there, so one goes back to the start first" % now.text)
        for i in range(6):
            slide(p, -640, "flick back")
            time.sleep(1.5)
            now = by_id("time_current")
            if now and now.text in ("00:00", "0:00"):
                break
    if tool(p, "tool_add_asset", "Add"):
        p.tap("Music or sound", wait=3)
        p.tap("Browse device", wait=6)
        pick(p, ["tune"], wait=1)
        at = note_button("note_tune", 20)
        if at:
            j.tap_xy(*at)
            p.count("End it with the film")
            time.sleep(3)
        seen("the song in")
        t = describe()
        end = order_of(t)[1]
        for a in t.get("audioClips", []):
            say("INFO", "sound %s at %s, %s to %s, volume %s, %s" % (a.get("displayName") or a.get("label"), a.get("offsetMs"),
                a.get("inPointMs"), a.get("outPointMs"), a.get("volumeLevel"), {k: v for k, v in a.items() if "duck" in k.lower()}))
        song = [a for a in t.get("audioClips", []) if a.get("sourceDurationMs", 0) > 100000]
        if check(len(song) == 1, "thumb: the song is in the film"):
            if song[0].get("offsetMs", 0) > 100:
                p.doubt("the song starts where the playhead stood (%.1f s), not at the start of the film" % (song[0]["offsetMs"] / 1000))
            check(abs(song[0].get("offsetMs", 0) + song[0]["outPointMs"] - song[0]["inPointMs"] - end) < 60,
                  "thumb: the song ends with the film")
        n = seen("quieter under the voice")
        if find("Duck under voice", n):
            p.tap("Duck under voice", n, wait=3)
            seen("ducked")
            describe()
        else:
            p.doubt("nothing in sight makes the song quieter under the voice")
        close_drawer(p)

    p.goal("to the middle of the film")
    for i in range(14):
        now = by_id("time_current")
        txt = now.text if now else ""
        say("INFO", "slide %d, the clock says '%s'" % (i, txt))
        try:
            m, sec = txt.replace(",", ".").split(":")[-2:]
            at = int(m) * 60 + float(sec)
        except ValueError:
            at = 0
        if at >= 60:
            break
        slide(p, 640, "flick along the film")
    seen("the middle")
    title(p, "And then home")
    t = describe()
    check(len(t.get("textOverlays", [])) == 2, "thumb: two titles")

    p.goal("move a clip to another place")
    t = by_id("editor_timeline_view")
    at = film_edge(BLUE)       # the seventh, which starts at 1:12
    if at:
        p.at(at[0] + 60, at[1], "the clip")
    seen("looking for a way to move a clip")
    if not tool(p, "tool_move", "Move"):
        p.doubt("no tool of the row moves a clip")
    n = seen("moving a clip")
    if find("Close", n, exact=True):
        close_drawer(p)
    elif not by_id("tool_move", n):
        p.count("Back")
        back()
    time.sleep(2)

    p.goal("see it")
    for i in range(6):
        slide(p, -640, "flick back")
    n = by_id("btn_play_pause")
    if n:
        p.at(n.cx, n.cy, "Play", wait=6)
        shot("playing")
        j.tap_xy(n.cx, n.cy)
        p.count("Pause")
        time.sleep(2)
        seen("after playing")
    say_state("the film before the export")
    if export(p):
        share(p)
    total(p)


WALKS = {k[5:]: v for k, v in list(globals().items()) if k.startswith("walk_")}

if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    try:
        for w in sys.argv[1:]:
            WALKS[w]()
    except SystemExit:
        raise
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
