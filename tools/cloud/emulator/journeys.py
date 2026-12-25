"""Whole journeys through today's build as a new user, one install each, a picture and the words of every screen.

  python3 journeys.py film     record the screen (Fill, then Fit), Library, Studio: title, captions, voice, export, share
  python3 journeys.py photo    a photo into JoyBrush, painted, animated, then into a Studio film

Made to be looked at by a person: a step that cannot be found is written down as a doubt and the walk goes on.
Helpers are stfirst.py's and jbfirst.py's."""
import subprocess
import sys
import time

import jbout as j
import stfirst as s
from jbfirst import Person, fresh, seen, to_lobby, to_page
from jbout import adb, back, check, find, say, sh, shot, swipe, ui

ALLOW = ("While using the app", "Only this time", "Allow", "Start now", "Entire screen", "Share screen", "Next", "Got it")


def front():
    return j.front()


def prompts(p, rounds=6):
    """Answer Android's and the app's own questions as a new user would: yes. Each one is pictured."""
    for _ in range(rounds):
        time.sleep(2)
        n = ui()
        if find("A single app", n):              # Android 14 asks which: the whole screen
            p.tap("A single app", n, wait=2)
            p.tap("Entire screen", wait=2)
            continue
        hit = next((x for w in ALLOW for x in n if x.text.strip().lower() == w.lower()), None)
        if not hit:
            return
        seen("a question")
        p.at(hit.cx, hit.cy, hit.text, wait=2)


def open_app():
    act = sh("cmd package resolve-activity --brief -c android.intent.category.LAUNCHER " + j.PKG).strip().split("\n")[-1]
    sh("am start -W -n " + act)
    time.sleep(5)


def first_of(p, names, wait=5, exact=False):
    n = ui()
    for w in names:
        if find(w, n, exact):
            return p.tap(w, n, exact=exact, wait=wait)
    p.doubt("nothing on the screen says any of: %s" % ", ".join(names))
    return False


def lobby_room(p, word):
    for _ in range(5):
        if p.tap(word, wait=5, exact=True):
            return True
        swipe(900, 560, 250, 560, 300)
        time.sleep(2)
    p.doubt("the lobby does not show %s" % word)
    return False


def down(p, words, tries=4):
    """Scroll down a page until one of the words shows."""
    for i in range(tries):
        n = ui()
        if any(find(w, n) for w in words):
            return True
        swipe(540, 1700, 540, 800, 500)
        time.sleep(2)
        seen("scrolled to find %s %d" % (words[0], i))
    return False


def record(p, shape):
    p.goal("record the screen, %s" % shape)
    if not find("Start recording") and not find("Record the screen"):
        first_of(p, ["New"], exact=True)          # the lobby's way into the full Capture page
        seen("after New in Capture")
        prompts(p)                                # Capture asks for the camera and microphone on the way in
        seen("the Capture page")
    if not p.tap("Screen", exact=True, wait=4):    # Capture opens on the camera; the screen is the middle tab
        first_of(p, ["Record the screen"])
    prompts(p)
    seen("screen recording page, before %s" % shape)
    if down(p, [shape], 3):
        p.tap(shape, wait=3)
        seen("%s chosen" % shape)
    else:
        p.doubt("no %s choice on the screen recording page" % shape)
    for _ in range(4):
        if find("Start recording"):
            break
        swipe(540, 800, 540, 1700, 500)
        time.sleep(1.5)
    if not first_of(p, ["Start recording"]):
        return
    prompts(p)
    time.sleep(3)
    sh("input keyevent KEYCODE_HOME")          # something of the phone's own gets filmed
    time.sleep(4)
    swipe(540, 1500, 540, 600, 400)
    time.sleep(3)
    back()
    shot("while recording, outside the app %s" % shape)
    open_app()
    seen("back in the app while recording %s" % shape)
    if not find("Stop"):
        lobby_room(p, "CAPTURE")
        seen("capture while recording %s" % shape)
    first_of(p, ["Stop"])
    time.sleep(6)
    seen("after Stop %s" % shape)


def tools_row(p):
    """Every tool a new user can reach by swiping the bottom row."""
    got = []
    for _ in range(6):
        for x in ui():
            if x.id.startswith("tool_") and not x.id.endswith(("_icon", "_label")) and x.id[5:] not in got:
                got.append(x.id[5:])
        shot("tool row")
        swipe(900, 2150, 300, 2150, 500)
        time.sleep(2)
    say("INFO", "tools in the bottom row: %s" % ", ".join(got))
    return got


def voiceover(p):
    p.goal("a voice over the film")
    play = s.by_id("btn_play_pause")
    if not s.tool(p, "tool_add_asset", "Add"):
        return
    if not find("Record voiceover"):
        swipe(540, 1900, 540, 1000, 500)
        time.sleep(2)
    seen("the Add sheet, looking for a voice")
    if not p.tap("Record voiceover", wait=4):
        return
    prompts(p, 3)
    time.sleep(4)
    shot("speaking")
    time.sleep(4)
    stop = play or find("Stop")
    if stop:
        p.at(stop.cx, stop.cy, "Stop", wait=4)
    seen("the voice recorded")
    say("INFO", "sounds saved: %s" % [a.get("displayName") or a.get("label") for a in s.describe().get("audioClips", [])])
    s.close_drawer(p)
    s.coach(p)


def captions(p, row):
    p.goal("captions")
    for rid in row:
        if "caption" in rid or "transcri" in rid or "word" in rid:
            if s.tool(p, "tool_" + rid, rid):
                time.sleep(3)
                seen("captions tool " + rid)
                if first_of(p, ["Transcribe", "Add captions", "Captions", "Auto captions"]):
                    prompts(p, 2)
                    time.sleep(20)
                    seen("after asking for captions")
                s.close_drawer(p)
                return
    p.doubt("no tool in the row is called captions or transcript")


def walk_film():
    p = Person("new user")
    fresh()
    s.media()
    to_lobby(p, look=True)
    seen("the lobby, first time")
    lobby_room(p, "CAPTURE")
    seen("capture room, first time")
    record(p, "Fill")
    record(p, "Fit")
    p.goal("find the takes in the Library")
    open_app()
    for _ in range(3):                             # back to the lobby from wherever recording left us
        if "com.fadcam.MainActivity" in front() and find("LIBRARY"):
            break
        back()
    open_app()
    for _ in range(3):
        if find("LIBRARY"):
            break
        swipe(540, 1800, 540, 700, 400)
        time.sleep(2)
    first_of(p, ["LIBRARY"])
    n = seen("the Library after two takes")
    cards = [x for x in n if x.long and x.b[3] - x.b[1] > 150]
    if not check(bool(cards), "the Library shows a card"):
        j.finish()
    p.at(cards[0].cx, cards[0].cy, "open the newest card", wait=7)
    seen("the newest take opened")
    if s.EDITOR not in front():
        if not p.tap("Open in Studio", wait=6):
            back()
            p.count("hold the card")
            swipe(cards[0].cx, cards[0].cy, cards[0].cx, cards[0].cy, 1000)
            time.sleep(4)
            seen("the card held")
            first_of(p, ["Open in Studio"])
    if not check(s.wait_editor(), "the take opens in Studio"):
        shot("no editor")
        j.finish()
    seen("the take in Studio")
    s.coach(p)
    row = tools_row(p)
    s.title(p, "My first film")
    captions(p, row)
    voiceover(p)
    if s.export(p):
        s.share(p)
    p.done()


def walk_studio():
    """The Studio half on clips from the phone: the emulator cannot open a screen take (no ffmpeg build for its chip)."""
    p = Person("new user")
    fresh()
    s.media()
    to_lobby(p)
    s.new_film(p, ["beach"])
    s.coach(p)
    s.title(p, "My first film")               # before anything sweeps the tool row to its far end
    voiceover(p)
    captions(p, tools_row(p))
    if s.export(p):
        s.share(p)
    p.done()


def walk_photo():
    p = Person("new user")
    fresh()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "mandelbrot=s=1200x1600", "-frames:v", "1", "/tmp/holiday.jpg"], check=True)
    adb("push", "/tmp/holiday.jpg", "/sdcard/Download/holiday.jpg")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/holiday.jpg")
    to_lobby(p, look=True)
    if not to_page(p, look=True):
        j.finish()
    p.goal("bring a photo onto the page")
    seen("a new page")
    for door in ("boards, rulers and guides", "tap:=Layers", "ask it to add layers"):
        if door.startswith("tap:"):
            j.do(door)
            time.sleep(3)
        else:
            p.tap(door, wait=3)
        seen("door " + door)
        n = ui()
        hit = next((w for w in ("Photo", "Picture", "Image", "Import") if find(w, n)), None)
        if hit:
            p.tap(hit, n, wait=5)
            break
        back()
    seen("asked for a photo")
    if not (find("holiday") and s.pick(p, ["holiday"])):
        first_of(p, ["Photo", "Gallery", "Files", "Browse"])
        if not s.pick(p, ["holiday"]):
            back()
    time.sleep(4)
    seen("the photo on the page")
    p.goal("put the photo down, paint on it")
    p.at(783, 2157, "the tick that puts it down", wait=3)
    seen("photo put down")
    p.draw(.2, .35, .8, .55)
    p.draw(.3, .6, .7, .45)
    seen("painted on the photo")
    p.tap("Brush — tap again", wait=2)            # as a person would, when the stroke did not paint
    p.draw(.2, .35, .8, .55)
    seen("painted with the brush picked again")
    p.goal("make it move")
    if p.tap("boards, rulers and guides", wait=3):
        seen("boards and guides")
        first_of(p, ["Animation board"], wait=4)
        seen("after Animation board, before anything is dragged")
        p.draw(.25, .3, .75, .65, ms=900)          # a board is dragged out where it goes
        time.sleep(3)
        seen("the board dragged out")
        first_of(p, ["Apply"], wait=4)
        seen("an animation board")
    for k in range(3):
        p.draw(.4 + .1 * k, .4, .46 + .1 * k, .55)
        seen("frame %d painted" % (k + 1))
        first_of(p, ["Add a frame", "Add frame", "Next frame", "New frame"], wait=3)
    first_of(p, ["Play"], wait=1)
    shot("playing")
    time.sleep(2)
    shot("playing later")
    first_of(p, ["Pause", "Stop"], wait=2)
    p.goal("send it to Studio")
    seen("the animation, looking for a way out")
    j.files_menu()                              # a new user's way out: Joybot, Files, Export
    seen("Joybot, Files")
    j.menu_row("Export…")
    time.sleep(2)
    seen("the way out of JoyBrush")
    if not find("Send to Studio") and j.menu_row("Choose a format  ›"):
        time.sleep(3)
        seen("Choose a format")
    if j.menu_row("Send to Studio  ›") or p.tap("Send to Studio", wait=3):
        p.count("Send to Studio")
        seen("Send to Studio chosen")
        p.at(540, 2068, "Export, the sheet's own button", wait=8)   # the screen reader dump does not list this sheet
        time.sleep(15)
        prompts(p, 3)
    else:
        p.doubt("the Export menu has no Send to Studio")
    seen("after sending it on")
    if s.EDITOR not in front():
        open_app()
        for _ in range(4):
            if "com.fadcam.MainActivity" in front():
                break
            back()
        lobby_room(p, "STUDIO")
        seen("studio room")
        first_of(p, ["Start one", "New"])
        seen("new project sheet")
        first_of(p, ["Black clip", "Blank", "Empty", "Browse device"], wait=6)
        seen("after choosing how to start")
        first_of(p, ["Create", "OK"], wait=8)
        if check(s.wait_editor(), "a film to put the drawing in opens"):
            s.coach(p)
            if s.tool(p, "tool_add_asset", "Add"):
                seen("the Add sheet, looking for the drawing")
                if not first_of(p, ["Animation", "Drawing", "JoyBrush", "Sprite"]):
                    swipe(540, 1900, 540, 900, 500)
                    time.sleep(2)
                    seen("the Add sheet, further down")
                    first_of(p, ["Animation", "Drawing", "JoyBrush", "Sprite"])
                seen("choosing the drawing")
    else:
        time.sleep(5)
        seen("Studio with the drawing")
    p.done()


if __name__ == "__main__":
    {"film": walk_film, "photo": walk_photo, "studio": walk_studio}[sys.argv[1]]()
    j.finish()
