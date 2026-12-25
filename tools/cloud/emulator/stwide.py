"""Studio on wide screens: a phone held sideways and a tablet both ways round, by thumb, with a pen and with big text.

  python3 stwide.py <drawers|tools|puppet> <up|side|tab|tabup> [pen] [big]      Uses jbout.py's checks (labels, overlaps, crashes) and
  jbfirst.py's touch screen (a real double tap, a real pen). Needs Pillow and ffmpeg.

A made-up project with long names: a film of two pictures, two titles, a video laid over it, a sprite and a sound. Every
drawer and each of its tabs, every tool of the bottom row, the picked set's buttons and the export sheet are opened and
pictured. Said for each: buttons without words, off the screen, over each other or too close for a thumb; how much of
the picture a panel covers; and FAIL when a panel makes the picture smaller (the owner's rule: never).
"""
import hashlib
import json
import os
import re
import subprocess
import sys
import time

import jbfirst as f
import jbout as j
import viewtree
from jbout import adb, back, check, find, front, say, sh, shot, ui

EDITOR = "FaditorEditorActivity"
PID = "TEST-wide"
LONG = "My holiday by the sea with everyone, part two (final)"
CLOSE = 34          # dp from the middle of one button to the middle of the next
RED = (200, 40, 40)

_init = j.Node.__init__


def _with_id(self, n, parents):
    _init(self, n, parents)
    self.id = (n.get("resource-id") or "").split("/")[-1]


j.Node.__init__ = _with_id
pen = 0
rest = None         # the picture's size with nothing open


def seed():
    from PIL import Image
    d = "files/faditor/projects/" + PID
    sh("run-as %s mkdir -p %s" % (j.PKG, d))
    for n, c in (("A", RED), ("B", (40, 70, 200))):
        Image.new("RGB", (360, 640), c).save("/tmp/%s.png" % n)
    subprocess.run("ffmpeg -v error -y -f lavfi -i sine=f=220:d=5 /tmp/S.wav", shell=True)
    subprocess.run("ffmpeg -v error -y -f lavfi -i testsrc2=s=640x360:r=30:d=4 -c:v libx264 -pix_fmt yuv420p /tmp/P.mp4", shell=True)
    star = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets", "sprite_fx")
    doc = json.load(open(star + "/project.json"))
    subprocess.run(["cp", star + "/sheet.png", "/tmp/sheet.png"])

    def key(v):
        return [{"t": 0, "v": v, "e": "LINEAR"}]

    def clip(i, name, **k):
        return dict(id="TEST-" + i, sourceUri="project://%s.png" % i, imageClip=True, inPointMs=0, outPointMs=4000,
                    sourceDurationMs=3600000, audioMuted=True, displayName=name, **k)

    def title(i, text, y):
        return dict(id="TEST-" + i, text=text, colorInt=-1, centerX=.5, centerY=y, sizeFraction=.07, startMs=0, endMs=4000,
                    layerId=i)
    doc.update(id=PID, name=LONG)
    tl = doc["timeline"]
    tl.pop("layers", None)
    tl["clips"] = [clip("A", "Grandma waving from the harbour wall at sunset"), clip("B", "Dog")]
    tl["textOverlays"] = [title("t1", "HELLO", .2), title("t2", "A rather long line of words for a title", .35)]
    boat = clip("P", "The boat coming in past the lighthouse", layerId="video", overlayStartMs=0,
                               overlayTransform=dict(x=key(.5), y=key(.55), scale=key(.5), rotation=key(0.)))
    boat.update(sourceUri="project://P.mp4", imageClip=False, sourceDurationMs=4000)
    tl["overlayClips"] = [boat]
    tl["audioClips"] = [dict(id="TEST-s", sourceUri="project://S.wav", sourceDurationMs=5000, inPointMs=0, outPointMs=5000,
                             offsetMs=0, displayName="Waves on the beach, recorded by the lighthouse")]
    for s in tl.get("spriteOverlays", []):
        s.update(centerY=.8, sizeFraction=.25)
    json.dump(doc, open("/tmp/project.json", "w"))
    for n in ("A.png", "B.png", "P.mp4", "S.wav", "sheet.png", "project.json"):
        adb("push", "/tmp/" + n, "/data/local/tmp/" + n)
        sh("chmod 644 /data/local/tmp/%s; run-as %s cp /data/local/tmp/%s %s/%s" % (n, j.PKG, n, d, n))


def views():
    open("/tmp/top.txt", "w", encoding="utf-8").write(sh("dumpsys activity top"))
    return [v for v in viewtree.views("/tmp/top.txt") if v["vis"]]


def box(name, vs=None):
    for v in vs if vs is not None else views():
        b = v["box"]
        if (v["id"] == name or v["cls"].endswith(name)) and b[2] > b[0] and b[3] > b[1]:
            return b
    return None


def play(frames, at_once=False):
    """Touch frames in screen places, turned to the panel's own way up."""
    w, h = j.size_now
    turned = [{k: ((h - y, x, p) if j.side_now == 1 else (x, y, p)) for k, (x, y, p) in fr.items()} for fr in frames]
    if j.side_now == 1:
        j.size_now = (h, w)
    try:
        f.fingers(turned, tool=pen, at_once=at_once)
    finally:
        j.size_now = (w, h)


def touch(x, y):
    play([{0: (x, y, .6)}] * 5)


def dtap(x, y, gap=3):
    # both taps inside the app's 320 ms; a frame is slower than 10 ms on a busy emulator (a tablet's took 60 and more: the two
    # taps were too far apart five times running, 12-24), so gap 0 sends the whole pair in one go
    play([{0: (x, y, .6)}] * 2 + [{}] * max(1, gap) + [{0: (x, y, .6)}] * 2, at_once=gap == 0)
    time.sleep(4)


def hold(x, y):
    play([{0: (x, y, .6)}] * 80)
    time.sleep(1.5)


def drag(x0, y0, x1, y1, ms=400):
    n = max(8, ms // 12)
    play([{0: (x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n, .6)} for i in range(n + 1)])


def open_editor(side):
    sh("am force-stop " + j.PKG)
    time.sleep(2)
    sh("am start -n %s/com.fadcam.ui.RoomDoorActivity -e room studio -e project_id %s" % (j.PKG, PID))
    for _ in range(20):
        time.sleep(3)
        if EDITOR in front() and box("btn_play_pause"):
            break
    time.sleep(4)
    j.turn(side)                # the launcher turns the screen back when the app is stopped
    time.sleep(3)
    for _ in range(2):
        n = find("Got it", exact=True)
        if n:
            touch(n.cx, n.cy)
            time.sleep(1.5)
    return EDITOR in front()


def picture(vs=None):
    """Where the 9:16 picture is on the screen: its frame, less the bars at its sides."""
    b = box("player_container", vs) or (0, 0, 1, 1)
    w, h = b[2] - b[0], b[3] - b[1]
    pw = min(w, h * 9 / 16.)
    ph = pw * 16 / 9.
    return (b[0] + (w - pw) / 2, b[1] + (h - ph) / 2, b[0] + (w + pw) / 2, b[1] + (h + ph) / 2)


def on_picture(fx, fy):
    b = picture()
    return b[0] + (b[2] - b[0]) * fx, b[1] + (b[3] - b[1]) * fy


def film_y(sound=False):
    """A place in the middle of the red clip on the timeline, or on the sound's blue strip; None when it is not there."""
    from PIL import Image
    p = "/tmp/film.png"
    open(p, "wb").write(adb("exec-out", "screencap", "-p", raw=True))
    im = Image.open(p).convert("RGB")
    t = box("editor_timeline_view")
    if not t:
        return None

    def red(q):
        return q[0] > 110 and q[1] < 110 and q[2] < 110 and q[0] > q[1] + 50
    x = int((t[0] + t[2]) / 2 + 30 * j.DENSITY)
    if sound:       # by its own colour: on a small phone the little picture (red too) lies over the lanes and was tapped instead
        ys = [y for y in range(t[1], min(t[3], im.height), 2) if (lambda q: q[2] > 200 and 130 < q[1] < 210 and q[0] < 160)(im.getpixel((x, y)))]
        return (x, ys[len(ys) // 2]) if len(ys) > 5 else None
    ys = [y for y in range(t[1], min(t[3], im.height), 2) if red(im.getpixel((x, y)))]
    return (x, ys[len(ys) // 2]) if len(ys) > 5 else None


def close_ones(where, nodes):
    out = [n for n in nodes if n.pkg == j.PKG and (n.click or n.long) and n.on and n.b[2] > n.b[0] and n.b[3] > n.b[1]]
    out = [n for n in out if not any(n in m.parents for m in out)]
    for i, a in enumerate(out):
        for c in out[i + 1:]:
            dx, dy = abs(a.cx - c.cx) / j.DENSITY, abs(a.cy - c.cy) / j.DENSITY
            k = ("close", a.words()[:30] or a.id, c.words()[:30] or c.id)
            if max(dx, dy) < CLOSE and k not in j.seen_faults:
                j.seen_faults.add(k)
                say("LOOK", "[%s] close: %s %s and %s %s, %d dp apart" % (where, a.words()[:40] or a.id, a.b,
                                                                          c.words()[:40] or c.id, c.b, max(dx, dy)))


last_picture, same = None, 0


def frozen(path):
    """The third picture in a row without one changed point. Twice on 12-23 the emulator's display stopped taking the app's
    frames ("dequeueBuffer failed, error = -110") while its controls went on: such pictures prove nothing."""
    global last_picture, same
    now = hashlib.md5(open(path, "rb").read()).hexdigest()
    same = same + 1 if now == last_picture else 0
    last_picture = now
    return same >= 2


def see(name):
    """Picture, controls, and what a panel does to the picture."""
    if frozen(shot(name)):
        say("LOOK", "FROZEN [%s] the picture does not change any more" % name)
    nodes = ui(2)
    w, h = j.size_now
    with open("%s/ui_%03d.txt" % (j.OUT, j.shots), "w", encoding="utf-8") as o:
        o.write(name + ("" if nodes else "  (the screen could not be read)") + "\n")
        for n in nodes:
            if n.text or n.desc or n.click:
                o.write("%s%s %s | %s | %s | %s\n" % ("c" if n.click else "-", "L" if n.long else "-", n.b, n.text[:120],
                                                      n.desc[:160], n.id))
    j.crashes(name)
    j.audit(name, nodes, w, h)
    close_ones(name, nodes)
    vs = views()
    d, pic = box("ObjectDrawer", vs), picture(vs)
    size = (pic[2] - pic[0], pic[3] - pic[1])
    if rest and box("player_container", vs) and size[1] < rest[1] * .97:
        say("FAIL", "[%s] the picture is smaller: %d x %d px, was %d x %d" % ((name,) + size + rest))
    if d:
        ox, oy = min(d[2], pic[2]) - max(d[0], pic[0]), min(d[3], pic[3]) - max(d[1], pic[1])
        cover = 100 * max(0, ox) * max(0, oy) / max(1, size[0] * size[1])
        say("INFO", "[%s] drawer %d x %d dp at %s, over %d %% of the picture" % (
            name, (d[2] - d[0]) / j.DENSITY, (d[3] - d[1]) / j.DENSITY, d, cover))
        small = size[1] < h * .45 and size[0] < w * .2
        if small and cover > 5:
            say("FAIL", "[%s] the drawer stands on the small picture" % name)
        # its own close button: on the screen, whole, and in its top corner (the sound drawer's was pushed off the edge)
        if nodes and "keyboard" not in name and not any(n.id.endswith("button1") for n in nodes):    # (a question over it)
            shut = [n for n in nodes if n.desc == "Close" and n.b[0] >= d[0] and n.b[2] <= d[2]
                    and n.b[1] >= d[1] and n.b[3] <= d[1] + 60 * j.DENSITY and n.b[2] - n.b[0] >= 30 * j.DENSITY]
            say("PASS" if shut else "FAIL", "[%s] the drawer's close button is in sight" % name)
            if name == "sound":     # a slider squeezed to its knob cannot be moved (12-25: Level, on a small phone)
                for what in ("Level", "Fade in"):
                    bar = [n for n in nodes if n.desc == what]
                    wide = max([n.b[2] - n.b[0] for n in bar] or [0]) / j.DENSITY
                    say("PASS" if wide >= 60 else "FAIL", "[%s] the %s slider has room for a finger: %d dp" % (name, what, wide))
        if d[0] < 0 or d[1] < 0 or d[2] > w or d[3] > h:
            say("LOOK", "[%s] the drawer goes off the screen: %s of %d x %d" % (name, d, w, h))
    if EDITOR not in front():
        say("INFO", "[%s] in front: %s" % (name, front()))
    return nodes


TABS = 24, 110      # dp under the drawer's top where the tab buttons may start


def pills(d):
    """The tab buttons in an open drawer, left to right: a name but no words of their own, on the line under the header."""
    dp = j.DENSITY
    row = [n for n in ui(2) if n.pkg == j.PKG and n.click and n.desc and not n.text and not n.id.startswith("btn_")
           and not n.desc.startswith(("Drawer ", "Frost")) and d[0] <= n.b[0] and n.b[2] <= d[2]
           and d[1] + TABS[0] * dp <= n.b[1] <= d[1] + TABS[1] * dp and n.b[3] - n.b[1] <= 48 * dp]
    if not row:
        return []
    top = min(n.b[1] for n in row)
    return sorted((n for n in row if abs(n.b[1] - top) < 6 * dp), key=lambda n: n.b[0])


def tabs(name):
    """Each tab of the open drawer, by the name it had at the start."""
    d = box("ObjectDrawer")
    names = [n.desc for n in pills(d)] if d else []
    say("INFO", "%s: tabs: %s" % (name, ", ".join(names) or "none seen"))
    for t in names:
        d = box("ObjectDrawer")
        n = next((n for n in pills(d) if n.desc == t), None) if d else None
        if not n:
            say("INFO", "%s: %s is not there now" % (name, t))
            continue
        touch(n.cx, n.cy)
        time.sleep(2.5)
        see("%s tab %s" % (name, t.split(".")[0][:20]))


def keyboard():
    return "mInputShown=true" in sh("dumpsys input_method")


def close_all(name):
    """Back, as a person would: one for the keyboard, one for the drawer. Then the cross."""
    for k in range(3):
        d, up = box("ObjectDrawer"), keyboard()
        say("INFO", "%s: before Back %d: drawer %s, keyboard %s" % (name, k + 1, d, "up" if up else "away"))
        if not d or EDITOR not in front():
            break
        back()
        time.sleep(1)
    if not check(not box("ObjectDrawer"), "Back closes the drawer: " + name):
        shot(name + "_still_open")
        n = find("Close", exact=True)
        if n:
            touch(n.cx, n.cy)
            time.sleep(1.5)


def drawers(side):
    on = {"title": .2, "video over it": .55, "sprite": .8}
    todo, again = ["title", "video over it", "sprite", "sound"], set()
    while todo:
        name = todo.pop(0)
        if name == "sound" or box("ObjectDrawer") or same >= 2:
            open_editor(side)       # the sprite's frames stand over the sound's lane; nothing left open from the last one
        if name in on:
            at = on_picture(.5, on[name])
        else:
            at = film_y(name == "sound")
        if not at:
            say("FAIL", "%s: not found on the timeline" % name)
            shot(name + "_missing")
            continue
        touch(*at)                  # picked first, as the second tap of a pair belongs to the picked thing
        time.sleep(2)
        for gap in (3, 1, 0, 0):
            dtap(*at, gap=gap)
            if box("ObjectDrawer"):
                break
        if not check(bool(box("ObjectDrawer")), "a double tap opens the drawer: " + name):
            shot(name + "_no_drawer")
            open_editor(side)
            continue
        see(name)
        tabs(name)
        close_all(name)
        if same >= 2:
            if name in again:
                say("FAIL", "%s: the picture froze twice, nothing was seen of it" % name)
            else:
                again.add(name)
                todo.insert(0, name)
                say("INFO", "%s: the picture froze; the editor is opened again and it is walked once more" % name)
        if EDITOR not in front():
            open_editor(side)


def by_id(rid, nodes):
    return next((n for n in nodes if n.id == rid and n.b[2] - n.b[0] > 20 and n.b[3] > n.b[1]), None)


TOOLS = ("tool_text tool_sticker tool_audio tool_sprites tool_visualizer tool_adjustment tool_captions tool_transcript tool_split "
         "tool_speed tool_opacity tool_move tool_flip tool_rotate tool_crop tool_filter tool_canvas tool_loop tool_transitions "
         "tool_motion_blur tool_mute tool_silence tool_beats tool_align tool_settings tool_add_asset").split()


def tools(side):
    todo, met = list(TOOLS), 0
    w, h = j.size_now
    for _ in range(9):
        nodes = ui()
        row = box("faditor_tools_scroll")
        for t in list(todo):
            n = by_id(t, nodes)
            if not n or n.b[0] < 0 or n.b[2] > w or (n.b[2] - n.b[0]) < 30 * j.DENSITY:
                continue
            todo.remove(t)
            met += 1
            touch(n.cx, n.cy)
            time.sleep(3)
            see(t)
            back()
            if box("ObjectDrawer"):
                back()
            if EDITOR not in front():
                say("INFO", "%s: Back left the editor" % t)
                open_editor(side)
                break
        if not todo or not row:
            break
        y = (row[1] + row[3]) / 2
        drag(row[0] + (row[2] - row[0]) * .8, y, row[0] + (row[2] - row[0]) * .25, y, 500)
        time.sleep(1.5)
    say("INFO", "%d tools opened; not on the row now: %s" % (met, " ".join(todo)))
    picking(side)
    for rid, name in (("btn_soft_snap", "snapping"), ("btn_undo", "history")):
        n = by_id(rid, ui())
        if n:
            hold(n.cx, n.cy)
            see(name)
            back()
    for rid, name in (("btn_export", "export"), ("btn_ai_assistant", "Joybot")):
        if EDITOR not in front():
            open_editor(side)
        n = by_id(rid, ui())
        if check(bool(n), "%s is on the screen" % name):
            touch(n.cx, n.cy)
            time.sleep(3)
            see(name)
            back()


def picking(side):
    """The Select button, one thing picked, its More, and the settings behind a hold."""
    n = by_id("btn_select_mode", ui())
    if not check(bool(n), "the Select button is on the screen"):
        return
    touch(n.cx, n.cy)
    time.sleep(1.5)
    touch(*on_picture(.5, .2))
    time.sleep(1)
    see("picking")
    m = find("Fade, trim, line up")
    if m:
        touch(m.cx, m.b[1] + 14 * j.DENSITY)
        time.sleep(2)
        see("picking More")
        back()
    n = by_id("btn_select_mode", ui())
    if n:
        hold(n.cx, n.cy)
        see("how picking works")
        back()
    back()
    if EDITOR not in front():
        open_editor(side)


def pins():
    """The saved pins of the video over the film, as {name: type}."""
    time.sleep(5)               # it saves itself a moment after the change
    out = {}

    def walk(o):
        if isinstance(o, dict):
            if isinstance(o.get("pins"), list):
                for n, p in enumerate(o["pins"]):
                    if isinstance(p, dict):
                        out[p.get("name") or n] = str(p.get("t"))
            for v in o.values():
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    raw = sh("run-as %s cat files/faditor/projects/%s/project.json" % (j.PKG, PID))
    try:
        walk(json.loads(raw))
    except ValueError:
        say("INFO", "the project could not be read: %s" % raw[:200])
    return out


def puppet_tab(side):
    """Opens the drawer of the video over the film, at its Puppet tab."""
    at = on_picture(.5, .55)
    touch(*at)
    time.sleep(2)
    for gap in (3, 2, 4, 5, 1):
        dtap(*at, gap=gap)
        if box("ObjectDrawer"):
            break
    if not box("ObjectDrawer"):     # a slow machine can miss every double tap; a hold opens it too
        say("INFO", "no double tap was taken; held instead")
        hold(*at)
        time.sleep(3)
    d = box("ObjectDrawer")
    n = None
    if d and find("Pin controls"):
        return True             # a thing with pins opens at its puppet
    say("INFO", "at the drawer's top: %s" % [(n.desc or n.text, n.b) for n in ui(2) if d and n.click and n.b[1] < d[1] + 60 * j.DENSITY])
    for _ in range(4):          # upright the tabs share a line with the item's own buttons, and slide in its left half
        row = [k for k in ui(2) if d and k.click and k.desc and k.pkg == j.PKG and d[1] - 4 <= k.b[1] < d[1] + 110 * j.DENSITY
               and not k.id.startswith("btn_")] if not side else pills(d) if d else []
        n = next((n for n in row if "uppet" in n.desc and n.b[2] - n.b[0] > 30 * j.DENSITY), None)
        say("INFO", "tabs: %s" % [(n.desc, n.b[0]) for n in row])
        mine = [k for k in row if k.cx < (d[0] + d[2]) / 2]
        if n or len(mine) < 2:
            break
        j.swipe(mine[-1].cx, mine[-1].cy, mine[0].cx, mine[0].cy, 500)
        time.sleep(1.5)
    if not check(bool(n), "the Puppet tab is there"):
        shot("no_puppet_tab")
        return False
    touch(n.cx, n.cy)
    time.sleep(3)
    return True


def puppet(side):
    """Puppet's four buttons: off the small picture, a pin dragged out, its type changed, a pin dropped back on them."""
    if not puppet_tab(side):
        return
    see("puppet")
    dp = j.DENSITY

    def strip():
        n = find("Pin controls")
        return n.b if n else None
    b, pic = strip(), picture()
    if not check(bool(b), "Puppet's four buttons are on the screen"):
        return
    ox, oy = min(b[2], pic[2]) - max(b[0], pic[0]), min(b[3], pic[3]) - max(b[1], pic[1])
    say("INFO", "buttons at %s, picture %s" % (b, tuple(int(v) for v in pic)))
    if side:
        check(ox <= 0 or oy <= 0, "the buttons do not lie on the picture")
    check(b[0] >= 0 and b[1] >= 0 and b[2] <= j.size_now[0] and b[3] <= j.size_now[1], "all four are on the screen")

    def button(i):
        b = strip()
        across = 1 if b[3] - b[1] > 3 * (b[2] - b[0]) else 4 if b[2] - b[0] > 3 * (b[3] - b[1]) else 2
        return b[0] + (29 + 51 * (i % across)) * dp, b[1] + (29 + 51 * (i // across)) * dp
    one, two = on_picture(.42, .54), on_picture(.6, .56)
    for k, to in enumerate((one, two)):
        drag(*button(0), *to, ms=900)
        time.sleep(1)
        shot("pin_%d_dragged_out" % (k + 1))
        got = pins()
        check(len(got) == k + 1, "dragged from the buttons onto the picture: %d pin(s): %s" % (k + 1, got))
        d = box("ObjectDrawer")
        check(bool(side) or not d or d[3] < two[1], "the drawer leaves the picture free for the next pin (it ends at %s)" % (d and d[3]))
    before = pins()
    hold(*button(0))
    shot("pin_types_shown")
    touch(*button(1))
    time.sleep(1)
    shot("pin_type_picked")
    after = pins()
    check(before != after and sum(before[k] != after.get(k) for k in before) == 1, "hold, then one tap picks the type: %s to %s" % (before, after))
    drag(*one, *button(3), ms=900)
    time.sleep(1)
    shot("pin_dropped_on_the_buttons")
    playing = by_id("btn_play_pause", ui())
    check(bool(playing) and "pause" not in playing.text, "letting go of a pin stops the film it set going")
    check(len(pins()) == 1, "a pin dropped on the buttons is gone: %s" % pins())
    n = by_id("btn_undo", ui())
    if n:
        touch(n.cx, n.cy)
        check(len(pins()) == 2, "one Undo brings it back")
    close_all("puppet")
    see("puppet closed")


def main():
    global pen, rest
    what, where, more = sys.argv[1], sys.argv[2], sys.argv[3:]
    if where in ("tab", "tabup"):
        now = j.size()
        side = 0 if (now[0] > now[1]) == (where == "tab") else 1
    else:
        side = 1 if where == "side" else 0
    seed()
    if "big" in more:
        sh("settings put system font_scale 1.3")
    try:
        check(f.fingers_ready(), "the touch screen can be driven")
        check(open_editor(side), "the editor opens")
        d = re.findall(r"(\d+)", sh("wm density"))
        j.DENSITY = int(d[-1]) / 160.
        w, h = j.size_now
        say("INFO", "%s %s: screen %d x %d px, %d x %d dp" % (where, " ".join(more), w, h, w / j.DENSITY, h / j.DENSITY))
        pen = 1 if "pen" in more else 0
        b = picture()
        see("editor")
        rest = (b[2] - b[0], b[3] - b[1])
        say("INFO", "the picture is %d x %d px, %d %% of the screen's height" % (rest + (100 * rest[1] / h,)))
        {"drawers": drawers, "tools": tools, "puppet": puppet}[what](side)
    finally:
        sh("settings put system font_scale 1.0; settings put system user_rotation 0")
    j.finish()


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sh("logcat -G 8M")
    main()
