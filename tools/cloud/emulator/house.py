"""BAK-2: moving house. A full, messy Joy Creator folder goes through every move a person makes, and every file and every room is
compared before and after. Nothing may be lost, doubled or silently older.

  python3 house.py <walk>   walks at the bottom. Emulator only: it wipes the app and the test folder, over and over.
"""
import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tarfile
import time
import uuid
import zipfile

import lobfirst  # noqa: F401  (gives jbout the app's own quick list of its window)
import jbout as j
from lobfirst import F, Person, fresh, lobby, to_lobby, ui

sh, say, check, shot, find, tap_xy, back, front = j.sh, j.say, j.check, j.shot, j.find, j.tap_xy, j.back, j.front
HERE = os.path.dirname(os.path.abspath(__file__))
A = HERE + "/assets"
REPO = os.path.abspath(HERE + "/../../..")
DATA = "/data/data/" + j.PKG
OUTSIDE = "/sdcard/Android/data/%s" % j.PKG
HOUSE = "/tmp/house"
ME = {"place": F}


def door(args):
    sh("am start -n %s/com.fadcam.ui.RoomDoorActivity %s" % (j.PKG, args))


# ── the folder: made once, from a project and a drawing the app itself wrote ──

def print_of(data):
    """Fingerprint.java's, so the made-up projects know their files as the app's own do."""
    c, h = 64 * 1024, hashlib.sha256()
    if len(data) <= 3 * c:
        h.update(data)
    else:
        for at in (0, len(data) // 2 - c // 2, len(data) - c):
            h.update(data[at:at + c])
    return "v1:%d:%s" % (len(data), h.hexdigest()[:24])


def put(rel, data):
    p = os.path.join(HOUSE, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    open(p, "wb").write(data)


def picture(n, side=220):
    import random
    r = random.Random(n)
    import struct
    import zlib
    rows = b"".join(b"\0" + bytes(r.getrandbits(8) for _ in range(side * 3)) for _ in range(side))

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", side, side, 8, 2, 0, 0, 0)) + \
        chunk(b"IDAT", zlib.compress(rows, 1)) + chunk(b"IEND", b"")


def drawing(n):
    """The old-line drawing as a drawing of its own: another id, everything else as it was."""
    out = io.BytesIO()
    with zipfile.ZipFile(A + "/bigline-old-small.joybrush") as z, zipfile.ZipFile(out, "w") as o:
        for i in z.infolist():
            b = z.read(i)
            if i.filename == "document.json":
                b = re.sub(rb'("id"\s*:\s*")[^"]+(")', rb"\g<1>house-%d\2" % n, b, count=1)
            o.writestr(i, b, i.compress_type)
    return out.getvalue()


PROJECTS = [  # where, name, its pictures
    ("", "Beach day", ["Beach.png", "Umbrella.png"]), ("", "Untitled", ["Assets/one.png"]), ("Client A", "Untitled", ["Client A/logo.png"]),
    ("Client A", "Launch film", ["Client A/logo.png", "Client A/deep/er/hero.png"]), ("", "تسجيل العيد", ["صورة ١٢٣.png"]),
    ("", "👩‍👧 party 🎉", ["👩‍👧 party 🎉.png"]), ("Café menü", "100% #1 & co", ["Café menü/100% #1.png"]),
    ("Old", "A copy of Beach day", ["Beach.png"]), ("", "Sermon - it's (final) [v2]", ["Assets/one.png", "Assets/two.png"]),
    ("Client A/deep/er", "Buried", ["Client A/deep/er/hero.png"])]
DRAWINGS = [("", "Dino"), ("", "Rex"), ("Client A", "Dino"), ("صور", "رسم"), ("Old", "Drawing 1"), ("", "Drawing 1")]


def make_house():
    """One project by the app, then the whole folder from it."""
    if os.path.isdir(HOUSE):
        return
    p = Person("house")
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    fresh()
    to_lobby(p)
    door("-e room studio --es seed_test 'TEST house'")
    time.sleep(12)
    j.key("KEYCODE_HOME")
    time.sleep(10)
    text = sh("cat '%s/TEST house.joyproject'" % F)
    if not check('"timeline"' in text, "house: the app wrote a project to start from"):
        shot("no project")
        j.finish()
    seed = json.loads(text)
    pics = {}
    for n, (where, name, uses) in enumerate(PROJECTS):
        o = json.loads(json.dumps(seed))
        o["id"], o["name"], o["lastModified"] = str(uuid.UUID(int=n + 1)), name, 1790000000000 + n * 1000
        clip = o["timeline"]["clips"][0]
        o["timeline"]["clips"] = []
        files = {}
        for k, pic in enumerate(uses):
            if pic not in pics:
                pics[pic] = picture(len(pics), 220 if len(pics) else 900)
                put(pic, pics[pic])
            c = json.loads(re.sub(r"joy:[^\"]+", "joy:" + pic, json.dumps(clip, ensure_ascii=False)))
            c["id"] = str(uuid.UUID(int=1000 + n * 10 + k))
            c["displayName"] = "clip %d.%d" % (n, k)
            o["timeline"]["clips"].append(c)
            files[pic] = print_of(pics[pic])
        o["joyFolder"] = {"version": 1, "files": files, "sidecars": {"bookmarks.json": {"bookmarks": [n]}}}
        put((where + "/" if where else "") + name + ".joyproject", json.dumps(o, indent=2, ensure_ascii=False).encode())
    for n, (where, name) in enumerate(DRAWINGS):
        put((where + "/" if where else "") + name + ".joybrush", drawing(n))
    root = REPO + "/app/src/main/assets"
    for src, rel in ((root + "/avatar/pip.character.json", "Pip.character.json"), (root + "/textlab/looks/blaze.text.json", "Supplies/Looks/My blaze.text.json"),
                     (REPO + "/app/src/androidTest/assets/spritelab-web/grid.sprite.json", "Hopper.sprite.json"), (A + "/edge_media/emu_clip.mp4", "Films/Beach day.mp4"),
                     (A + "/edge_media/emu_tune.mp3", "Films/Lullaby.mp3")):
        if os.path.isfile(src):
            put(rel, open(src, "rb").read())
        else:
            say("INFO", "house: no " + src)
    put("Supplies/Looks/House words.caption.json", json.dumps({"id": "custom_house", "label": "House words", "base": -1, "active": -5317, "bold": True, "anim": "POP"}).encode())
    fonts = sh("ls /system/fonts | grep -m1 -i 'cutive\\|coming\\|dancing'").strip()
    f = j.adb("exec-out", "cat", "/system/fonts/" + fonts, raw=True)
    put("Supplies/Fonts/House hand.ttf", f)
    put("Notes/Song ideas.md", "# Song ideas\n![[Beach.png]]\nrain on a tin roof\n".encode())
    put("no ending", b"kept as it is")
    put("half a project.joyproject", b"{\"schemaVersion\": 7, \"name\": \"Holiday\", \"timel")
    put("empty.mp4", b"")
    for n in range(24):
        put("Films/Trip/take %02d.mov" % n, os.urandom(3_000_000 + n))
    say("INFO", "house: %d files, %.0f MB" % (sum(len(x[2]) for x in os.walk(HOUSE)),
                                             sum(os.path.getsize(os.path.join(d, x)) for d, _, fs in os.walk(HOUSE) for x in fs) / 1e6))


def furnish(into=F, only=None, skip=None):
    """The made folder on the phone, as a computer or a cable puts it there."""
    if only or skip:
        t = "/tmp/house_part"
        shutil.rmtree(t, ignore_errors=True)
        for d, _, fs in os.walk(HOUSE):
            for x in fs:
                if (only and not x.endswith(only)) or (skip and x.endswith(skip)):
                    continue
                to = os.path.join(t, os.path.relpath(d, HOUSE))
                os.makedirs(to, exist_ok=True)
                shutil.copy2(os.path.join(d, x), to)
        j.adb("push", t + "/.", into + "/", timeout=300)
    else:
        j.adb("push", HOUSE + "/.", into + "/", timeout=300)


# ── what is there ──

MINE = re.compile(r"^\.joycreator/|\.joytmp$|\.joyold$|\.\d+x\d+\.sprite\.webp$")     # the last: a look's own preview, made when it is shown


def folder(place=None):
    place = place or ME["place"]
    out = {}
    for l in sh("cd '%s' && find . -type f -exec sha1sum {} +" % place, 240).splitlines():
        g = re.match(r"([0-9a-f]{40})\s+\*?\./(.*)", l)
        if g:
            out[g.group(2)] = g.group(1)
    return out


def versions(place=None):
    return [r for r in folder(place) if r.startswith(".joycreator/Versions/")]


def tar_of(*paths):
    b = j.adb("exec-out", "tar -cf - %s 2>/dev/null" % " ".join("'%s'" % p for p in paths), timeout=240, raw=True)
    try:
        return tarfile.open(fileobj=io.BytesIO(b))
    except tarfile.TarError:
        return None


def app():
    """What every room has: {projects: {id: ...}, drawings: {id: ...}, fonts, captions}, read from the app's own files."""
    out = {"projects": {}, "drawings": {}, "fonts": [], "captions": []}
    t = tar_of(DATA + "/files/faditor/projects", DATA + "/files/fonts", DATA + "/shared_prefs", OUTSIDE + "/files/joybrush")
    files = {m.name: t.extractfile(m).read() for m in t.getmembers() if m.isfile()} if t else {}
    links = {}
    here = folder()
    for n, b in files.items():
        if n.endswith("/project.json"):
            o = json.loads(b)
            lost, media = [], []

            def visit(v):
                if isinstance(v, dict):
                    for x in v.values():
                        visit(x)
                elif isinstance(v, list):
                    for x in v:
                        visit(x)
                elif isinstance(v, str) and re.match(r"(content|file|joy|project):", v):
                    if v not in links:
                        links[v] = where_is(v, here)
                    (media if links[v] else lost).append(links[v] or v)
            visit(o)
            marks = files.get(n.replace("/project.json", "/bookmarks.json"))
            out["projects"][o["id"]] = {"name": o["name"], "clips": [c.get("displayName") for c in o["timeline"].get("clips", [])],
                                        "media": sorted(media), "lost": lost, "marks": hashlib.sha1(marks).hexdigest()[:8] if marks else None}
        elif "/files/fonts/" in n:
            out["fonts"].append(hashlib.sha1(b).hexdigest())
        elif "/shared_prefs/" in n and b"custom_house" in b:
            out["captions"].append("custom_house")
    lib = next((b for n, b in files.items() if n.endswith("joybrush/library.json")), None)
    for k, e in (json.loads(lib).get("drawings", {}) if lib else {}).items():
        b = next((b for n, b in files.items() if n.endswith("joybrush/" + k)), None)
        out["drawings"][e.get("docId", k)] = {"name": e["name"], "says": hashlib.sha1(b).hexdigest() if b else None}
    out["fonts"].sort()
    return out


def where_is(link, here):
    """The content of the file a project points at, or None when it points at nothing."""
    from urllib.parse import unquote
    if link.startswith("content:") and "externalstorage" in link:
        doc = unquote(link.rsplit("/document/", 1)[-1])
        vol, _, path = doc.partition(":")
        full = {"primary": "/sdcard/", "home": "/sdcard/Documents/"}.get(vol, "/storage/%s/" % vol) + path
        if full.startswith(ME["place"] + "/"):
            return here.get(full[len(ME["place"]) + 1:])
        got = sh("sha1sum '%s' 2>/dev/null" % full.replace("'", "'\\''")).split()
        return got[0] if got else None
    if link.startswith("file:"):
        got = sh("sha1sum '%s' 2>/dev/null" % unquote(link[7:]).replace("'", "'\\''")).split()
        return got[0] if got else None
    return None if link.startswith("joy:") else "inside"


def settled(least=0, most=150):
    """The app's rooms once they have stopped changing."""
    end, was = time.time() + most, None
    while time.time() < end:
        now = app()
        if now == was and len(now["projects"]) + len(now["drawings"]) >= least:
            return now
        was = now
        time.sleep(6)
    return was


def rooms_shown():
    """How many the Library shows of each kind, as the person sees it."""
    out = {}
    for k in ("projects", "drawings", "characters", "documents", "supplies"):
        lobby()                 # a Library still open would answer with the list it had
        sh("logcat -c")
        door("-e room library-new -e kind " + k)
        was = None
        for _ in range(20):
            time.sleep(3)
            l = [x for x in sh("logcat -d -s LibraryDoor").splitlines() if "shown " in x]
            was, before = l, was
            if l and l == before:          # its last word: the list before this one may still speak first
                out[k] = int(re.search(r"shown (\d+):", l[-1]).group(1))
                break
    return out


def same(what, was, now, extra_files=(), extra_projects=0, extra_drawings=0):
    """Every file and every room, before and after."""
    f0, f1 = was["folder"], now["folder"]
    mine = lambda d: {k: v for k, v in d.items() if not MINE.search(k)}
    f0, f1 = mine(f0), mine(f1)

    def text(k):                 # a project's file is written again with new bookkeeping; what it says is compared below
        return k.endswith(".joyproject")
    gone = [k for k in f0 if k not in f1]
    changed = [k for k in f0 if k in f1 and f0[k] != f1[k] and not text(k)]
    new = [k for k in f1 if k not in f0 and not any(re.search(x, k) for x in extra_files)]
    check(not gone, "%s: every one of %d files is there%s" % (what, len(f0), ", missing: %s" % gone[:6] if gone else ""))
    check(not changed, "%s: none is different%s" % (what, ": %s" % changed[:6] if changed else ""))
    check(not new, "%s: none is there twice or out of nowhere%s" % (what, ": %s" % new[:6] if new else ""))
    a0, a1 = was["app"], now["app"]
    for kind, extra in (("projects", extra_projects), ("drawings", extra_drawings)):
        x, y = a0[kind], a1[kind]
        lost = [x[k]["name"] for k in x if k not in y]
        differ = ["%s: %s -> %s" % (x[k]["name"], x[k], y[k]) for k in x if k in y and x[k] != y[k]]
        check(not lost, "%s: %s: all %d on the list%s" % (what, kind, len(x), ", missing: %s" % lost if lost else ""))
        check(not differ, "%s: %s say what they said, with all their files%s" % (what, kind, ": %s" % differ[:2] if differ else ""))
        check(len(y) == len(x) + extra, "%s: %s: none doubled (%d, was %d)" % (what, kind, len(y), len(x)))
    check(a0["fonts"] == a1["fonts"] and a0["captions"] == a1["captions"], "%s: fonts and caption styles (%d, %d)" % (what, len(a1["fonts"]), len(a1["captions"])))
    if "shown" in was and "shown" in now and not (extra_projects or extra_drawings or extra_files):
        check(was["shown"] == now["shown"], "%s: the Library shows as many of each: %s, was %s" % (what, now["shown"], was["shown"]))


def look_at(name, least, shown=True):
    out = {"app": settled(least), "folder": folder()}
    if shown:
        out["shown"] = rooms_shown()
    lobby()
    shot(name)
    open(j.OUT + "/%s.json" % name.replace(" ", "_"), "w", encoding="utf-8").write(json.dumps(out, indent=1, ensure_ascii=False))
    say("INFO", "%s: %d files, %d projects, %d drawings, shown %s, %d earlier versions" % (
        name, len([k for k in out["folder"] if not MINE.search(k)]), len(out["app"]["projects"]), len(out["app"]["drawings"]), out.get("shown"), len(versions())))
    return out


ALL = len(PROJECTS) + len(DRAWINGS)


def moved_in(who):
    """A phone that has never seen the app, with the folder already on it."""
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    ME["place"] = F
    furnish()
    fresh()
    to_lobby(Person(who))
    sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)


def start():
    make_house()
    moved_in("house")
    was = look_at("before", ALL)
    a = was["app"]
    check(len(a["projects"]) == len(PROJECTS) and len(a["drawings"]) == len(DRAWINGS),
          "house: the rooms hold %d projects and %d drawings" % (len(a["projects"]), len(a["drawings"])))
    bad = {p["name"]: p["lost"] for p in a["projects"].values() if p["lost"]}
    check(not bad, "house: every project has its files %s" % (bad or ""))
    check(len(a["fonts"]) == 1 and len(a["captions"]) == 1, "house: the font and the caption style came in (%d, %d)" % (len(a["fonts"]), len(a["captions"])))
    return was


def launch(wait=8):
    sh("am force-stop " + j.PKG)
    act = sh("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + j.PKG).strip().split("\n")[-1]
    sh("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n " + act)
    time.sleep(wait)


def until(words, most=60):
    end = time.time() + most
    while time.time() < end:
        n = find(words, ui())
        if n:
            return n
        time.sleep(1)
    return None


def tap(words, most=20):
    n = until(words, most)
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(2)
    return bool(n)


# ── the moves ──

def backed_up():
    sh("am force-stop " + j.PKG)
    door("-e room backup-to --es name house.zip")
    ok = until("Backed up", 180)
    check(bool(ok), "the backup is made")
    j.adb("pull", OUTSIDE + "/files/backup-test/house.zip", "/tmp/house.zip", timeout=300)
    with zipfile.ZipFile("/tmp/house.zip") as z:
        check(z.testzip() is None, "the backup reads whole, %d files" % len(z.namelist()))


def bare_phone(who):
    """Reinstalled, an empty folder, and the backup on it."""
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    fresh()
    to_lobby(Person(who))
    sh("mkdir -p %s/files/backup-test" % OUTSIDE)
    j.adb("push", "/tmp/house.zip", OUTSIDE + "/files/backup-test/house.zip", timeout=300)
    sh("chmod -R 777 %s/files/backup-test" % OUTSIDE)


def restoring():
    sh("am force-stop " + j.PKG)
    door("-e room restore-from --es name house.zip")
    ok = until("Restore the backup", 120)
    if ok:
        n = find("Restore", ui(), True)
        tap_xy(n.cx, n.cy)
    return bool(ok)


def walk_backup():
    """Back up, wipe, reinstall, restore; then the same cut off half-way, twice; then onto a phone with newer work."""
    was = start()
    backed_up()

    bare_phone("reinstall")
    check(restoring(), "restore: the plan is shown")
    check(bool(until("Restored", 240)), "restore: finished")
    same("back up, wipe, restore", was, look_at("restored", ALL))

    bare_phone("cut off")
    check(restoring(), "cut off: the plan is shown")
    for _ in range(60):
        n = len(folder())
        if n > 12:
            break
    sh("am force-stop " + j.PKG)
    n = len([k for k in folder() if not MINE.search(k)])
    total = len([k for k in was["folder"] if not MINE.search(k)])
    check(0 < n < total, "cut off: the app was closed with %d of %d files back" % (n, total))
    launch(12)
    carry = find("Carry on", ui(), True) if until("stopped part-way", 20) else None
    check(bool(carry), "cut off: opening the app again says so, with the rest a tap away")
    shot("carry on")
    if carry:
        tap_xy(carry.cx, carry.cy)
        if until("Restore the backup", 90):
            n = find("Restore", ui(), True)
            tap_xy(n.cx, n.cy)
    else:
        restoring()
    check(bool(until("Restored", 240)), "cut off: the second go finishes")
    same("a restore cut off half-way", was, look_at("carried on", ALL))
    launch(10)
    check(not find("stopped part-way", ui()), "cut off: once done it is not asked again")

    # newer work here than in the backup: a project and a drawing worked on, one renamed, one made since, a film moved
    pid = str(uuid.UUID(int=1))
    edit(pid, "worked on since")
    launch(25)
    sh("cd '%s' && mv 'Films/Beach day.mp4' 'Films/Beach (moved).mp4' && printf 'more ideas' >> 'Notes/Song ideas.md'" % F)
    newer = look_at("newer work", ALL, False)
    check(newer["app"]["projects"][pid]["clips"][0] == "worked on since", "newer: the project was worked on")
    j.adb("push", "/tmp/house.zip", OUTSIDE + "/files/backup-test/house.zip", timeout=300)
    check(restoring(), "newer: the plan is shown")
    check(bool(until("Restored", 240)), "newer: finished")
    now = look_at("restored over newer", ALL + 1, False)
    same("restore over newer work", newer, now, extra_files=(r"\(backup .*\)",), extra_projects=1)
    old = [p for k, p in now["app"]["projects"].items() if k not in newer["app"]["projects"]]
    check(len(old) == 1 and old[0]["clips"] == was["app"]["projects"][pid]["clips"] and not old[0]["lost"],
          "newer: the backup's version is a project of its own beside it: %s" % old)
    crashes()


def walk_move():
    """The folder copied to a new phone, all at once and in pieces; then moved to another place; then to a card."""
    was = start()

    # its files come after its projects, and without the hidden folder, as a computer copies it
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    furnish(only=".joyproject")
    fresh()
    to_lobby(Person("copied"))
    lobby()
    early = settled(len(PROJECTS), 90)
    check(len(early["projects"]) == len(PROJECTS), "copied in pieces: the projects are on the list before their files (%d)" % len(early["projects"]))
    edit(str(uuid.UUID(int=4)), "changed while waiting")        # and one is worked on meanwhile
    launch(20)
    furnish(skip=".joyproject")
    for n in range(len(PROJECTS)):       # opening one is what joins it up with its files
        door("-e room studio -e project_id %s" % uuid.UUID(int=n + 1))
        time.sleep(7)
        if n == 0:
            shot("opened after its files came")
        j.key("KEYCODE_HOME")
        time.sleep(1)
    launch(15)
    now = look_at("copied in pieces", ALL)
    bad = {p["name"]: p["lost"] for p in now["app"]["projects"].values() if p["lost"]}
    check(not bad, "copied in pieces: every project found its files once they came %s" % (bad or ""))
    check(now["app"]["projects"][str(uuid.UUID(int=4))]["clips"][0] == "changed while waiting", "copied in pieces: the work done meanwhile is kept")
    now["app"]["projects"][str(uuid.UUID(int=4))]["clips"] = was["app"]["projects"][str(uuid.UUID(int=4))]["clips"]
    same("a new phone with the folder copied over", was, now)

    # the folder moved on the phone
    was = look_at("before the move", ALL)
    new = "/sdcard/Documents/Studio work/Joy"
    sh("am force-stop %s; mkdir -p '/sdcard/Documents/Studio work'; mv '%s' '%s'" % (j.PKG, F, new))
    launch(12)
    shot("folder gone")
    if choose("Documents", "Studio work", "Joy"):
        ME["place"] = new
        launch(15)
        same("the folder moved to another place", was, look_at("moved", ALL))

    # and to a card
    card = memory_card()
    if card:
        was = look_at("before the card", ALL)
        sh("am force-stop " + j.PKG)
        sh("cp -r '%s' '%s/Joy' && rm -rf '%s'" % (ME["place"], card, ME["place"]), 300)
        sh("chown -R media_rw:media_rw '%s/Joy'" % card)
        launch(12)
        if choose("CARD", "Joy"):
            ME["place"] = card.replace("/mnt/media_rw/", "/storage/") + "/Joy"
            launch(15)
            same("the folder moved to a memory card", was, look_at("on the card", ALL))
    crashes()


def memory_card():
    sh("sm set-virtual-disk true")
    for _ in range(15):
        time.sleep(2)
        d = re.search(r"disk:\S+", sh("sm list-disks"))
        if d:
            break
    else:
        say("DOUBT", "no virtual card on this emulator")
        return None
    sh("sm partition %s public" % d.group(0), 120)
    for _ in range(20):
        time.sleep(2)
        v = re.search(r"public:\S+ mounted (\S+)", sh("sm list-volumes all"))
        if v:
            say("INFO", "card: " + v.group(1))
            return "/mnt/media_rw/" + v.group(1)
    say("DOUBT", "the card is not mounted: " + sh("sm list-volumes all"))
    return None


def choose(*steps):
    """The app's own folder screen, then Android's picker, down to the folder."""
    sh("am start -n %s/com.fadcam.joyfolder.studio.JoyFolderSetupActivity" % j.PKG)
    time.sleep(4)
    n = next((x for x in (find(w, ui()) for w in ("Use a different folder", "Reconnect the folder", "Make my Joy Creator folder")) if x), None)
    if not n:
        lobfirst.look("no way to choose")
        return check(False, "the folder screen offers another folder")
    tap_xy(n.cx, n.cy)
    time.sleep(5)
    if steps[0] == "CARD":
        tap("Show roots", 8)
        n = next((x for x in (find(w, ui()) for w in ("Virtual SD", "SD card", "SDCARD", "Virtual")) if x), None)
        if n:
            tap_xy(n.cx, n.cy)
            time.sleep(3)
    else:
        for _ in range(6):                       # up to the top of the phone's storage
            if until(steps[0], 6):
                break
            crumb = [x for x in ui() if x.b[1] < 420 and x.click and x.text and x.b[0] < 500]
            if tap("Show roots", 4):
                r = find("Android SDK", ui()) or find("AOSP", ui()) or find("sdk", ui())
                tap_xy(r.cx, r.cy) if r else back()
            elif crumb:
                tap_xy(crumb[0].cx, crumb[0].cy)
            time.sleep(3)
    for s in steps[1:] if steps[0] == "CARD" else steps:
        n = find(s, ui(), True) or find(s, ui())
        if not n:
            lobfirst.look("picker has no " + s)
            return check(False, "the picker shows '%s'" % s)
        tap_xy(n.cx, n.cy)
        time.sleep(3)
    shot("picker there")
    n = find("ALLOW ACCESS TO", ui()) or find("USE THIS FOLDER", ui())
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(3)
        n = find("ALLOW", ui(), True)
        if n:
            tap_xy(n.cx, n.cy)
    time.sleep(10)
    lobfirst.look("chosen " + steps[-1])
    n = find("Copy them too", ui())
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(15)
    return True


# ── two phones: the same emulator, its app data put away and brought out ──

def edit(pid, words, **more):
    """Work done on a project whose copy to the folder is still owed: what the app itself finishes a moment after it opens."""
    p = DATA + "/files/faditor/projects/%s/project.json" % pid
    sh("am force-stop " + j.PKG)
    o = json.loads(sh("cat '%s'" % p))
    o["timeline"]["clips"][0]["displayName"] = words
    o["lastModified"] = max(o["lastModified"], int(time.time() * 1000)) + 1
    o.update(more)
    open("/tmp/p.json", "w", encoding="utf-8").write(json.dumps(o, ensure_ascii=False))
    owed = DATA + "/shared_prefs/joy_mirror_owed.xml"
    open("/tmp/owed.xml", "w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<boolean name=\"%s\" value=\"true\" />\n</map>\n" % pid)
    j.adb("push", "/tmp/p.json", "/data/local/tmp/p.json")
    j.adb("push", "/tmp/owed.xml", "/data/local/tmp/owed.xml")
    owner = sh("stat -c %%u:%%g %s" % DATA).strip()
    sh("cp /data/local/tmp/p.json '%s'; cp /data/local/tmp/owed.xml '%s'; chown %s '%s' '%s'; chmod 660 '%s'; restorecon '%s' '%s'" % (
        p, owed, owner, p, owed, owed, p, owed))


now_on = [None]


def phone(name):
    """This emulator becomes phone `name`: the other's app data is put away whole. The folder stays, as a sync app keeps it."""
    if now_on[0] == name:
        return
    sh("am force-stop " + j.PKG)
    if now_on[0]:
        sh("tar -cf /data/local/tmp/%s.tar -C / %s %s" % (now_on[0], DATA[1:], "data/media/0/Android/data/" + j.PKG), 240)
    sh("rm -rf %s/files %s/shared_prefs %s/databases /data/media/0/Android/data/%s/*" % (DATA, DATA, DATA, j.PKG))
    r = sh("tar -xf /data/local/tmp/%s.tar -C / && restorecon -R %s && echo ok" % (name, DATA), 240)
    if "ok" not in r:
        say("INFO", "phone %s: %s" % (name, r[-300:]))
    now_on[0] = name
    launch(20)


def said(pid):
    a = settled(1, 60)
    return a["projects"].get(pid, {}).get("clips", [None])[0], a


def walk_two():
    """Two phones and one synced folder: taking turns, both at once, a sync app's own leftovers, a rename, and drawings."""
    start()
    now_on[0] = "X"
    # the second phone: the app as new, the same folder
    sh("am force-stop %s; tar -cf /data/local/tmp/X.tar -C / %s data/media/0/Android/data/%s" % (j.PKG, DATA[1:], j.PKG), 240)
    fresh()
    to_lobby(Person("second phone"))
    now_on[0] = "Y"
    y = settled(ALL)
    check(len(y["projects"]) == len(PROJECTS) and len(y["drawings"]) == len(DRAWINGS), "two: the second phone has everything")
    pid = str(uuid.UUID(int=1))
    files0 = folder()

    # taking turns
    edit(pid, "Y was here")
    launch(25)
    phone("X")
    words, a = said(pid)
    check(words == "Y was here", "two: taking turns: X shows what Y did (%s)" % words)
    check(len(a["projects"]) == len(PROJECTS), "two: taking turns makes no copies (%d)" % len(a["projects"]))
    check(any("Beach day" in v for v in versions()), "two: what X had is kept as an earlier version")
    edit(pid, "X again")
    launch(25)
    phone("Y")
    words, a = said(pid)
    check(words == "X again" and len(a["projects"]) == len(PROJECTS), "two: and back (%s, %d projects)" % (words, len(a["projects"])))

    # both at once: X works while Y works, neither having seen the other
    edit(pid, "Y's evening")            # not opened yet: still only on Y
    phone_quiet("X")
    edit(pid, "X's evening")
    launch(25)
    phone("Y")
    words, a = said(pid)
    clips = sorted(p["clips"][0] for p in a["projects"].values() if p["clips"][0] in ("X's evening", "Y's evening"))
    check(clips == ["X's evening", "Y's evening"], "two: both at once: both evenings are kept, on the list (%s)" % clips)
    check(len(a["projects"]) == len(PROJECTS) + 1, "two: and once each (%d projects)" % len(a["projects"]))
    say("INFO", "two: names now: " + ", ".join(sorted(p["name"] for p in a["projects"].values())))
    lobby()
    shot("both evenings")
    phone("X")
    words, b = said(pid)
    clips = sorted(p["clips"][0] for p in b["projects"].values() if p["clips"][0] in ("X's evening", "Y's evening"))
    check(clips == ["X's evening", "Y's evening"] and len(b["projects"]) == len(a["projects"]), "two: X ends with the same two (%s, %d)" % (clips, len(b["projects"])))

    # a sync app that keeps the losing side under a name of its own
    pid2 = str(uuid.UUID(int=2))
    o = json.loads(sh("cat '%s/Untitled.joyproject'" % F))
    o["timeline"]["clips"][0]["displayName"] = "the losing side"
    o["lastModified"] += 5
    open("/tmp/c.joyproject", "w", encoding="utf-8").write(json.dumps(o, ensure_ascii=False))
    j.adb("push", "/tmp/c.joyproject", F + "/Untitled.sync-conflict-20261223-140501-ABCDEFG.joyproject")
    loser = zipfile_with(drawing(0), "note.txt", b"the losing side")
    open("/tmp/c.joybrush", "wb").write(loser)
    j.adb("push", "/tmp/c.joybrush", F + "/Dino.sync-conflict-20261223-140501-ABCDEFG.joybrush")
    before = settled(1, 60)
    launch(25)
    after = settled(1, 90)
    check("the losing side" in [p["clips"][0] for p in after["projects"].values()], "two: a sync app's losing side is on the list, a project of its own")
    check(after["projects"][pid2]["clips"] == before["projects"][pid2]["clips"], "two: and the project it clashed with is as it was")
    check(len(after["projects"]) == len(before["projects"]) + 1 and len(after["drawings"]) == len(before["drawings"]) + 1,
          "two: one of each, no more (%d projects, %d drawings)" % (len(after["projects"]), len(after["drawings"])))
    check(not [k for k in folder() if "sync-conflict" in k and not MINE.search(k)], "two: its odd name is gone from the folder")
    phone("Y")
    z = settled(1, 90)
    check(len(z["projects"]) == len(after["projects"]) and len(z["drawings"]) == len(after["drawings"]),
          "two: the other phone has the same number (%d, %d)" % (len(z["projects"]), len(z["drawings"])))

    # renamed on one
    pid3 = str(uuid.UUID(int=9))
    edit(pid3, "renamed and changed", name="Sunday talk")
    launch(25)
    phone("X")
    words, a = said(pid3)
    check(a["projects"][pid3]["name"] == "Sunday talk" and words == "renamed and changed", "two: a rename follows (%s)" % a["projects"][pid3]["name"])
    files = [k for k in folder() if k.endswith(".joyproject") and not MINE.search(k)]
    check(len([k for k in files if "Sunday talk" in k or "Sermon" in k]) == 1, "two: and it is one file: %s" % files)

    # painted on both: real strokes, through the real screen
    n0 = len(a["drawings"])
    keep = "/data/local/tmp/rex"
    sh("cp '%s/Rex.joybrush' %s.before" % (F, keep))
    paint("X")
    sh("am force-stop " + j.PKG)
    sh("cp '%s/Rex.joybrush' %s.x; cat %s.before > '%s/Rex.joybrush'" % (F, keep, keep, F))   # the sync app has not brought it over yet
    phone_quiet("Y")
    paint("Y")
    sh("am force-stop " + j.PKG)
    theirs, ours = sh("sha1sum %s.x" % keep).split()[0], sh("sha1sum '%s/Rex.joybrush'" % F).split()[0]
    check(theirs != ours, "two: painted on both: two different Rexes")
    sh("cat %s.x > '%s/Rex.joybrush'" % (keep, F))                      # now it has, straight over Y's
    launch(25)
    one = settled(1, 90)
    kept = sorted(d["name"] for d in one["drawings"].values() if d["says"] in (theirs, ours))
    earlier = [k for k, v in folder().items() if v in (theirs, ours) and MINE.search(k)]
    check(len(kept) == 2 or len(kept) == 1 and earlier, "two: painted on both: neither is lost (on the list %s, earlier versions %s)" % (kept, earlier))
    say("INFO", "two: %d drawings, were %d" % (len(one["drawings"]), n0))
    phone("X")
    two = settled(1, 90)
    says = lambda a: sorted(d["says"] or "" for d in a["drawings"].values())
    check(says(one) == says(two), "two: both phones end with the same drawings (%d, %d)" % (len(one["drawings"]), len(two["drawings"])))
    lobby()
    shot("two at the end")

    lost = [k for k in files0 if not MINE.search(k) and k not in folder() and "Sermon" not in k]
    check(not lost, "two: no file of the folder went missing %s" % lost)
    crashes()


def zipfile_with(b, name, data):
    f = io.BytesIO(b)
    with zipfile.ZipFile(f, "a") as z:
        z.writestr(name, data)
    return f.getvalue()


def phone_quiet(name):
    """The other phone, not opened yet."""
    global launch
    was, launch = launch, lambda *_: None
    try:
        phone(name)
    finally:
        launch = was


def paint(who):
    """The drawing opened last on this phone, a stroke, and back to the lobby (which copies it to the folder)."""
    launch(8)
    door("-e room library-new --ez all true -e q Rex --ez sheet true")
    time.sleep(8)
    if not tap("Open", 8):
        lobfirst.look("no open for " + who)
    ok = bool(j.wait_page())
    check(ok, "two: Rex opens on %s" % who)
    y = .3 if who == "X" else .6
    time.sleep(10)
    for n in range(3):
        j.stroke(.3, y + n * .05, .8, y + n * .05)
        time.sleep(3)
    shot("painted on " + who)
    back()
    time.sleep(12)
    lobby()
    time.sleep(6)


def crashes():
    n = sh("logcat -d -b crash | grep -c 'Process: %s'" % j.PKG).strip()
    check(n == "0", "the app never closed by itself (%s)" % n)
    if n != "0":
        open(j.OUT + "/crash.txt", "w").write(sh("logcat -d -b crash | tail -80"))


if __name__ == "__main__":
    {"backup": walk_backup, "move": walk_move, "two": walk_two}[sys.argv[1]]()
    j.finish()
