"""The "Films and space" page (cc.joycreator.space): what it says is what is there, and freeing some up frees that and nothing else.

  python3 spacepage.py    Emulator only: it wipes the app and the test folder.
"""
import json
import os
import subprocess
import sys
import time

sys.argv[1:] = ["page"]
import access as a
import libhunt as h
import libmess as m
import libsmall as small
import jbout as j

F, sh, say, check, shot, find, tap_xy = m.F, m.sh, m.say, m.check, m.shot, m.find, m.tap_xy
PAGE = "am start -W -n %s/cc.joycreator.space.FilmsSpaceActivity" % j.PKG
USED, BIG, KEEP = "Camera 2026-12-01 10.00.mp4", "Camera 2026-12-02 10.00.mp4", "Camera 2026-12-03 10.00.mp4"


def film(name, seconds, colour):
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=%s:s=640x360:d=%d,noise=alls=60:allf=t" % (colour, seconds),
                    "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "/tmp/space/" + name], check=True)


def seed():
    os.makedirs("/tmp/space", exist_ok=True)
    film(USED, 6, "red")
    film(BIG, 9, "green")
    film(KEEP, 4, "blue")
    j.adb("push", "/tmp/space/.", F + "/", timeout=200)
    link = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FJoyCreatorTest/document/primary%3ADocuments%2FJoyCreatorTest%2F" + USED.replace(" ", "%20")
    p = {"schemaVersion": 7, "id": "TEST-space", "name": "TEST space", "createdAt": 1796689329454, "lastModified": 1796689706543,
         "timeline": {"clips": [{"id": "TEST-c1", "sourceUri": link, "inPointMs": 0, "outPointMs": 3000, "sourceDurationMs": 6000}], "rippleMode": "ripple"},
         "canvasPreset": "original", "exportSettings": {"resolution": "ORIGINAL", "quality": "HIGH", "format": "MP4", "cleanAudio": False}}
    json.dump(p, open("/tmp/space.json", "w"))
    j.adb("push", "/tmp/space.json", "/data/local/tmp/space.json")
    sh("run-as %s sh -c 'mkdir -p files/faditor/projects/TEST-space vislab files/waveform_bands; cp /data/local/tmp/space.json files/faditor/projects/TEST-space/project.json; head -c 3000000 /dev/urandom > files/waveform_bands/x.bin'" % j.PKG)


def page(wait=14):
    sh("am force-stop " + j.PKG)
    time.sleep(1)
    sh(PAGE)
    time.sleep(wait)


def there():
    return sorted(x for x in h.files(F) if x.startswith("Camera"))


def press(words, exact=True, wait=3):
    n = small.reach("page", ("=" if exact else "") + words)
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(wait)
    return bool(n)


def main():
    m.start("films and space")
    seed()
    page()
    shot("page")
    w = h.words()
    for x in ("Films and space", " of film", "still fits, at the quality you film in", "Stays if you remove the app", "Free some up",
              "Empty the Trash", "Clear previews", "Films no project uses", "Projects", "Free"):
        check(x in w, "page: says '%s'" % x.strip())

    press("Films no project uses")
    time.sleep(3)
    shot("films no project uses")
    w = h.words()
    check(BIG in w, "unused: the big one is offered")
    check(USED not in w, "unused: the film a project uses is not offered")
    before = there()
    press("Move to Trash", True, 2)
    check(there() == before, "unused: with nothing ticked nothing moves")
    press(BIG, True, 1.5)
    shot("one ticked")
    press("Move to Trash,", False, 8)
    shot("after the move")
    check(there() == [USED, KEEP], "unused: the ticked one left the folder, the others stayed (%s)" % there())

    page()
    press("Empty the Trash")
    shot("trash row")
    press("Look inside", True, 5)
    shot("the trash over the page")
    check(BIG in h.words() or "Camera 2026-12-02" in h.words(), "trash: the film is in there")
    sh("input keyevent 4")
    time.sleep(3)
    check("Films and space" in h.words(), "trash: Back returns to the page")
    page()
    press("Empty the Trash")
    ns = [n for n in m.ui() if (n.text or "").strip() == "Empty the Trash"]
    if ns:
        n = max(ns, key=lambda q: q.cy)
        tap_xy(n.cx, n.cy)
        time.sleep(3)
    shot("asked first")
    w = h.words()
    check("undone" in w or "for good" in w, "trash: it asks before anything is gone (%s)" % w[:160])
    in_trash = [x for x in h.files(F, True) if "Trash" in x and x.endswith(".mp4")]
    check(len(in_trash) == 1, "trash: nothing is gone before the answer (%s)" % in_trash)
    for x in ("Empty trash",):
        n = [q for q in m.ui() if (q.text or "").strip() == x]
        if n:
            q = max(n, key=lambda z: z.cy)
            tap_xy(q.cx, q.cy)
            break
    time.sleep(8)
    shot("trash emptied")
    left = [x for x in h.files(F, True) if "Trash" in x and x.endswith(".mp4")]
    check(not left, "trash: emptied (%s)" % left)
    check(there() == [USED, KEEP], "trash: the films in the folder are untouched")

    page()
    press("Clear previews")
    shot("previews row")
    ns = [n for n in m.ui() if (n.text or "").strip() == "Clear previews"]
    if ns:
        n = max(ns, key=lambda q: q.cy)
        tap_xy(n.cx, n.cy)
    time.sleep(6)
    shot("previews cleared")
    check("x.bin" not in sh("run-as %s ls files/waveform_bands" % j.PKG), "previews: they are gone")
    check("project.json" in sh("run-as %s ls files/faditor/projects/TEST-space" % j.PKG), "previews: the project is still there")

    page()
    press("Change", True, 2)
    shot("folder row")
    check("Your folder" in h.words() and "Films elsewhere" in h.words(), "folder: both ways to change it are offered")
    press("The old page", True, 6)
    shot("the old page")
    check("Biggest files" in h.words() or "Inside the app" in h.words(), "the old page is one touch away")

    a.font("2.0")
    a.small_phone()
    page()
    shot("tiny, biggest text")
    j.size_now = j.size()
    press("Films no project uses", True, 3)
    shot("tiny, films no project uses")
    check(bool(find("Tick all", None, True)), "tiny: both buttons are there")
    a.font("1.0")
    sh("wm size 1080x2220; wm density 315")
    time.sleep(4)
    j.size_now = (1080, 2220)
    page()
    j.turn(1)
    time.sleep(4)
    shot("sideways")
    check(j.size()[0] > j.size()[1], "sideways: the screen is on its side")
    j.turn(0)
    m.alive("films and space")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        main()
    except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
        shot("walk_stopped")
    j.finish()
