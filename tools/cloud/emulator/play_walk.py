"""A walk through the Play build itself, the way a person who downloads it meets it (SHOW-1). Emulator only: it wipes the app.
  play_walk.py refuse     a fresh install; every permission Android asks for is refused, twice; every room must stay usable
  play_walk.py update     work made in an older version (apk-old/) is all there after the new version is installed over it
  play_walk.py offline    a fresh install with no internet from the first second
  play_walk.py icons      the debug build: Notes chosen as the app's icon and for a button in an older version (apk-old/), then the update
A picture and the words of every step are kept; a step fails when the app closed, crashed, froze, lost the person's work or, after a
refusal or without internet, says nothing about it."""
import glob
import hashlib
import html
import os
import re
import struct
import subprocess
import sys
import time
import zlib

import jbout as j

MODE = sys.argv[1]
WORDS = open(os.path.join(j.OUT, "words.txt"), "w", encoding="utf-8")
FOLDER = "/sdcard/Documents/JoyCreatorTest"
DENY = ("Don’t allow", "Don't allow", "Deny", "DENY", "Deny & don’t ask again", "Deny & don't ask again", "DENY & DON’T ASK AGAIN")
asked = []


def words():
    return [w for w in (n.text or n.desc for n in j.ui()) if w]


def all_words():
    """The words in every window: the app's messages float in one of their own, which the plain reading leaves out."""
    j.sh("uiautomator dump --windows /sdcard/all.xml", 40)
    xml = j.sh("cat /sdcard/all.xml")
    return [html.unescape(m) for m in re.findall(r'(?:text|content-desc)="([^"]+)"', xml)]


def top():
    m = re.search(r"(?:mResumedActivity|topResumedActivity)[^\n]*", j.sh("dumpsys activity activities"))
    return m.group(0) if m else ""


def tap(label, exact=True, wait=3, tries=2):
    for _ in range(tries):
        nodes = j.ui()
        n = j.find(label, nodes, True) or (None if exact else j.find(label, nodes))
        if n:
            j.tap_xy(n.cx, n.cy)
            time.sleep(wait)
            return True
        time.sleep(1)
    return False


def tap_id(rid, wait=3):
    n = next((m for m in j.ui() if m.rid == rid), None)
    if n:
        j.tap_xy(n.cx, n.cy)
        time.sleep(wait)
    return bool(n)


def quiet():
    for label in ("Got it", "Not now", "Skip", "Maybe later"):
        tap(label, wait=1.5, tries=1)


def refuse(where):
    """Every question Android has up is refused; what it asked is written down. True when there was one."""
    any_ = False
    for _ in range(6):
        if "ermission" not in top() or "GrantPermissions" not in top():
            break
        nodes = j.ui()
        q = next((n.text for n in nodes if "Allow" in n.text and "?" in n.text), "?")
        asked.append((where, q))
        j.say("INFO", "%s: Android asks: %s" % (where, q))
        j.shot(where + "_asks")
        n = next((j.find(d, nodes, True) for d in DENY if j.find(d, nodes, True)), None)
        if not n:
            j.key("KEYCODE_BACK")
        else:
            j.tap_xy(n.cx, n.cy)
        any_ = True
        time.sleep(2.5)
    return any_


def message(name, seconds=16):
    """The app's message bar, known in the picture by its title tab: a bright pink line on the lower part of the screen. It goes
    within seconds, before Android's slow reading of the words is done; the pictures kept are there to be read by a person."""
    end = time.time() + seconds
    seen = False
    while time.time() < end and not seen:
        w, h, px = j.pixels()
        for y in range(int(h * .8), h - 60, 3):
            run = 0
            for x in range(0, w, 4):
                i = (y * w + x) * 4
                run = run + 1 if px[i] > 170 and px[i + 1] < 70 and px[i + 2] > 120 else 0
                if run >= 45:
                    seen = True
                    break
            if seen:
                break
    j.shot(name + "_after")
    if seen:                           # the very picture it was seen in, and not one taken when it may be gone
        rows = b"".join(b"\0" + px[y * w * 4:(y + 1) * w * 4] for y in range(h))
        part = lambda kind, d: struct.pack(">I", len(d)) + kind + d + struct.pack(">I", zlib.crc32(kind + d))
        with open(os.path.join(j.OUT, name + "_message.png"), "wb") as f:
            f.write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + part(b"IDAT", zlib.compress(rows, 6))
                    + part(b"IEND", b""))
    j.check(seen, "%s: the app's message comes up" % name)


def step(name, want=None):
    """The state after a step: the app is up, in front, without a crash; [want]: one of these words must be on the screen."""
    j.shot(name)
    w = all_words() if want else words()
    WORDS.write("== %s\n%s\n" % (name, "\n".join(w)))
    WORDS.flush()
    up = bool(j.sh("pidof " + j.PKG).strip())
    j.check(up and not j.crashes(name), "%s: the app is running" % name)
    if want:
        said = " | ".join(w).lower()
        j.check(any(k.lower() in said for k in want), "%s: it says so plainly (%s): %s" % (name, "/".join(want), said[:260]))


def lobby():
    j.sh("am force-stop " + j.PKG)
    time.sleep(1)
    j.sh("am start -n %s/com.fadcam.SplashActivity" % j.PKG)
    time.sleep(9)
    quiet()


def go(activity, extra="", wait=10):
    j.sh("am force-stop " + j.PKG)
    j.sh("am start -n %s/%s %s" % (j.PKG, activity, extra))
    time.sleep(wait)
    if MODE != "refuse":
        quiet()


def first_run(refuse_folder=False):
    """The intro and the folder step, as a person goes through them."""
    for p in ("com.android.documentsui", "com.google.android.documentsui"):
        j.sh("pm enable " + p)
    j.sh("mkdir -p " + FOLDER)
    time.sleep(6)
    j.sh("am start -n %s/com.fadcam.SplashActivity" % j.PKG)
    time.sleep(9)
    step("first_launch")
    for _ in range(10):
        if "JoyFolderSetup" in top() or "MainActivity" in top():
            break
        refuse("intro")
        if not any(tap(b, wait=3, tries=1) for b in ("Start creating", "Continue", "Next", "Let me in", "Get started", "Got it", "Skip", "Not now")):
            j.swipe(900, 1200, 150, 1200, 300)
            time.sleep(2)
    step("folder_step")
    if "JoyFolderSetup" not in top():
        return j.say("INFO", "no folder step: " + top())
    if refuse_folder:
        tap("Make my Joy Creator folder", False, 6)
        for _ in range(4):
            if "documentsui" not in top():
                break
            j.key("KEYCODE_BACK")
            time.sleep(2)
        step("folder_refused")
        j.check("JoyFolderSetup" in top() or "MainActivity" in top(), "leaving Android's folder picker comes back to the app: " + top()[-90:])
    tap("Make my Joy Creator folder", False, 7)
    tap("Documents", wait=3)
    tap("JoyCreatorTest", False, 3)
    for b in ("USE THIS FOLDER", "Use this folder", "ALLOW ACCESS TO", "Allow access to"):
        if tap(b, False, 3, 1):
            break
    tap("ALLOW", wait=6) or tap("Allow", wait=6)
    step("folder_chosen")
    tap("Start creating", False, 5, 1)
    quiet()
    for _ in range(10):
        if "MainActivity" in top():
            break
        time.sleep(1)
    j.check("MainActivity" in top(), "the first run ends in the lobby: " + top()[-90:])
    refuse("lobby")
    step("lobby")


NEED = ("allow", "permission", "settings", "needs")


def refusals():
    # The messages' frosted glass is a copy of the screen, and over MusicScape's picture the emulator's software graphics take
    # over five seconds for one: Android calls that frozen. Without Android's blur the app draws them solid.
    j.sh("settings put global disable_window_blurs 1")
    first_run(True)
    granted = [l.strip() for l in j.sh("dumpsys package " + j.PKG).split("runtime permissions:")[-1].splitlines() if "granted=true" in l]
    j.say("INFO", "granted before anything was asked: %s" % granted)
    for time_ in (1, 2):                   # the second time Android may not ask again by itself: the app has to say what to do
        t = "_%d" % time_
        go("com.fadcam.MainActivity", "--ei navigate_to_tab 0")
        refuse("capture_open" + t)
        step("capture_open" + t)
        tap("Record with the camera", wait=3)          # Capture opens on what was used last
        refuse("capture_camera_open" + t)
        tap("Start recording", wait=4)
        refuse("camera" + t)
        step("camera" + t, NEED)
        go("com.fadcam.MainActivity", "--ei navigate_to_tab 0")
        refuse("capture_sound_open" + t)
        tap("Record sound only", wait=3)
        tap("Start recording", wait=4)
        refuse("sound" + t)
        step("sound" + t, NEED)
        go("com.fadcam.MainActivity", "--ei navigate_to_tab 0")
        refuse("capture_screen_open" + t)
        tap("Record the screen", wait=3)
        tap("Start recording", wait=4)
        refuse("screen" + t)
        if "MediaProjection" in top():
            tap("Cancel", wait=3) or j.back()
        step("screen" + t)
        go("com.fadcam.MainActivity", "--ei navigate_to_tab 2")
        refuse("remote_open" + t)
        tap("Turn Remote on", False, 6)
        refuse("remote" + t)
        step("remote" + t)
        go("com.fadcam.MainActivity", "--es open_overlay library")
        refuse("library" + t)
        step("library" + t)
        go("cc.joycreator.avatar.AvatarRoomActivity", wait=14)
        refuse("avatar_open" + t)
        tap("Record", False, 4, 1)
        refuse("avatar_record" + t)
        step("avatar" + t)
        go("com.fadcam.vislab.room.VisLabActivity", "--ez vislab_still true", 12)
        refuse("musicscape_open" + t)
        for b in ("Microphone", "Mic", "Listen"):
            if tap(b, False, 1, 1):
                break
        refuse("musicscape_mic" + t)
        message("musicscape" + t)      # the second time Android does not ask, and the message has the way to its settings
        step("musicscape" + t)
        go("cc.joycreator.joybrush.android.JoyBrushActivity", wait=14)
        refuse("joybrush" + t)
        j.swipe(250, 900, 800, 1200, 600)
        step("joybrush" + t)
        lobby()
        refuse("lobby_again" + t)
        for _ in range(9):
            if tap_id("lobby_hero_overlay", 5):
                break
            j.swipe(950, 700, 120, 700, 350)
            time.sleep(2.5)
        step("overlay" + t)
        # Studio: a voice laid over the film
        lobby()
        tap("Start one") or tap("New")
        tap("Record, or bring in a sound", False, 12)
        refuse("studio_open" + t)
        for b in ("Voiceover", "Voice-over", "Record voice", "Record"):
            if tap(b, False, 4, 1):
                break
        refuse("studio_voice" + t)
        step("studio" + t)
    j.say("INFO", "Android asked %d times: %s" % (len(asked), sorted({q for _, q in asked})))
    j.check(len(asked) >= 2, "Android's questions really came up and were refused (else this walk proves nothing)")
    granted = [l.strip().split(":")[0] for l in j.sh("dumpsys package " + j.PKG).split("runtime permissions:")[-1].splitlines() if "granted=true" in l]
    j.say("INFO", "granted at the end: %s" % granted)


def install(folder, fresh):
    apks = sorted(glob.glob(folder + "/piece-*.apk")) or glob.glob(folder + "/*.apk")
    r = subprocess.run(["adb", "install-multiple" if len(apks) > 1 else "install"] + ([] if fresh else ["-r"]) + apks,
                       capture_output=True, text=True, timeout=400)
    return r.returncode == 0 and "Success" in r.stdout + r.stderr, (r.stdout + r.stderr)[-300:]


def version():
    said = j.sh("dumpsys package " + j.PKG)
    return " ".join(re.findall(r"(?:versionCode=\d+|versionName=\S+|firstInstallTime=[^\n]+)", said)[:3])


def files():
    keep = [l for l in j.sh("find %s -type f -exec md5sum {} +" % FOLDER, 120).splitlines() if l.strip()]
    return {l.split(None, 1)[1]: l.split()[0] for l in keep if len(l.split(None, 1)) == 2}


def clip_project():
    """The made-up speech clip becomes a Studio project, the way a person shares one in."""
    vid = re.search(r"_id=(\d+)", j.sh("content query --uri content://media/external/video/media --projection _id:_display_name | grep TEST_speech"))
    if not vid:
        return j.say("FAIL", "the made-up speech clip is not on the phone")
    j.sh("am force-stop " + j.PKG)
    j.sh("am start -a android.intent.action.SEND -t video/mp4 --grant-read-uri-permission --eu android.intent.extra.STREAM "
         "content://media/external/video/media/%s -n %s/com.fadcam.joyfolder.studio.ShareInActivity" % (vid.group(1), j.PKG))
    time.sleep(7)
    tap("Start a project with it", False, 14)
    quiet()
    return True


def tool(rid):
    """A tool of Studio's row, which is slid left until it shows."""
    for _ in range(7):
        nodes = j.ui()
        n = next((m for m in nodes if m.rid.endswith(rid)), None)
        if n and n.cx < 1040:
            j.tap_xy(n.cx, n.cy)
            time.sleep(4)
            return True
        row = next((m for m in nodes if m.rid.endswith("tool_split") or m.rid.endswith("tool_crop") or m.text in ("Crop", "Duplicate")), None)
        if not row:
            return False
        j.swipe(920, row.cy, 160, row.cy, 400)
        time.sleep(2)
    return False


def update():
    if not glob.glob("apk-old/*.apk"):
        return j.say("FAIL", "no older version to start from (apk-old/)")
    j.adb("uninstall", j.PKG, timeout=90)
    ok, said = install("apk-old", True)
    if not j.check(ok, "the older version installs fresh: " + said):
        return
    was = version()
    j.sh("pm grant %s android.permission.READ_MEDIA_VIDEO" % j.PKG)     # a real Share lends the file; this script's cannot
    first_run()
    # work in the older version: a Studio project and a drawing
    lobby()
    made = clip_project()
    step("old_studio")
    j.check(made and "FaditorEditorActivity" in top(), "a Studio project is made in the older version")
    j.key("KEYCODE_BACK")
    time.sleep(6)
    go("cc.joycreator.joybrush.android.JoyBrushActivity", wait=14)
    j.swipe(250, 800, 800, 1200, 700)
    j.swipe(800, 800, 250, 1200, 700)
    time.sleep(3)
    step("old_drawing")
    before = j.pixels()
    j.key("KEYCODE_HOME")
    time.sleep(8)
    go("com.fadcam.MainActivity", "--es open_overlay library")
    step("old_library")
    listed = [w for w in words() if len(w) > 3]
    j.sh("am force-stop " + j.PKG)
    kept = files()
    ok, said = install("apk", False)
    if not j.check(ok, "the new version installs over the older one: " + said):
        return
    j.say("INFO", "from %s to %s" % (was, version()))
    now = files()
    gone = [f for f in kept if f not in now]
    j.check(not gone, "every file of the person's folder is still there (%d of them) %s" % (len(kept), gone[:4]))
    j.sh("am start -n %s/com.fadcam.SplashActivity" % j.PKG)
    time.sleep(12)
    step("new_first_launch")
    j.check("IntroScreen" not in top() and "JoyFolderSetup" not in top(), "no intro and no folder question again: " + top()[-90:])
    quiet()
    step("new_lobby")
    go("com.fadcam.MainActivity", "--es open_overlay library", 12)
    step("new_library")
    now_listed = words()
    # by name: the ages move on, and since 12-24 the app's own looks are not listed as the person's
    j.check("My drawing" in listed and "TEST_speech" in listed, "the older version listed the drawing and the clip")
    j.check(all(w in now_listed for w in ("My drawing", "TEST_speech")) and any("PROJECT" in w for w in now_listed),
            "the drawing, the clip and the project are still listed: %s" % now_listed[:30])
    go("cc.joycreator.joybrush.android.JoyBrushActivity", wait=16)
    step("new_drawing")
    after = j.pixels()
    w, h = after[0], after[1]
    j.check(j.changed(before, after, (int(w * .2), int(h * .3), int(w * .78), int(h * .62))) < .04, "the drawing looks as it did (%.3f of it differs)"
            % j.changed(before, after, (int(w * .2), int(h * .3), int(w * .78), int(h * .62))))
    lobby()
    # the Studio project opens from the lobby's own row
    tap("Carry on", True, 14)
    step("new_studio")
    j.check("FaditorEditorActivity" in top(), "the older version's Studio project opens: " + top()[-90:])
    j.key("KEYCODE_BACK")
    time.sleep(4)
    j.crashes("the end")


ROOMS = (("studio_lobby", "com.fadcam.MainActivity", ""), ("capture", "com.fadcam.MainActivity", "--ei navigate_to_tab 0"),
         ("remote", "com.fadcam.MainActivity", "--ei navigate_to_tab 2"), ("library", "com.fadcam.MainActivity", "--es open_overlay library"),
         ("joybrush", "cc.joycreator.joybrush.android.JoyBrushActivity", ""), ("avatar", "cc.joycreator.avatar.AvatarRoomActivity", ""),
         ("musicscape", "com.fadcam.vislab.room.VisLabActivity", "--ez vislab_still true"), ("titlescreen", "cc.joycreator.textlab.TextLabActivity", ""),
         ("spritelab", "com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity", ""))
OFF = ("internet", "offline", "no connection", "not connected", "online", "wi-fi", "network")


def offline():
    j.sh("svc wifi disable; svc data disable")
    time.sleep(4)
    out = j.sh("ping -c 1 -W 3 8.8.8.8 2>&1 | tail -2")
    j.check("0 received" in out or "unreachable" in out.lower(), "the phone really has no internet: " + out.strip()[-80:])
    first_run()
    for name, act, extra in ROOMS:
        go(act, extra, 13)
        step("offline_" + name)
    # what needs the internet says so
    go("com.fadcam.ui.faditor.ai.ChatAssistantActivity", wait=8)
    step("offline_joybot")
    box = next((n for n in j.ui() if n.cls == "EditText"), None)
    if box:
        j.tap_xy(box.cx, box.cy)
        time.sleep(1.5)
        j.sh("input text 'Write%sme%sa%spoem%sabout%sthe%ssea'")
        time.sleep(1)
        tap("Send", False, 9)
        step("offline_joybot_asked")
    go("com.fadcam.MainActivity", "--ei navigate_to_tab 2")
    tap("Turn Remote on", False, 7)
    step("offline_remote_on", OFF)
    # captions need the speech model, which is fetched the first time
    if clip_project():
        j.check(tool("tool_transcript"), "Studio's Transcript is there")
        tap("OK", True, 4, 1)                              # the first time: Add a transcript source?
        step("offline_transcript")
        tap_id("transcript_model_fast", .5) or tap("Fast timing", False, .5)
        message("offline_transcribe", 40)
        step("offline_transcribe")
    lobby()
    step("offline_end")
    j.sh("svc wifi enable; svc data enable")


def launcher_ways():
    out = j.sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " + j.PKG)
    return [l.strip().split("/")[-1] for l in out.splitlines() if l.strip().startswith(j.PKG + "/")]


def home():
    j.key("KEYCODE_HOME")
    time.sleep(1.5)
    j.key("KEYCODE_HOME")
    time.sleep(3)


def drawer(name):
    """All apps of the home screen, as far as the app's own row; the names in it that are the app's or its disguise."""
    home()
    w, h, _ = j.pixels()
    j.swipe(w // 2, int(h * .85), w // 2, int(h * .2), 350)
    time.sleep(3)
    for i in range(6):
        nodes = j.ui()
        hit = [n for n in nodes if n.text in ("Joy Creator", "Joy Creator Beta", "Notes")]
        if hit:
            break
        j.swipe(w // 2, int(h * .75), w // 2, int(h * .4), 500)
        time.sleep(2)
    j.shot(name)
    return hit


def reach(what, rid, low, high):
    """Taps a label, or a control by its id, and scrolls up between [low] and [high] (parts of the screen) until it is there."""
    w, h, _ = j.pixels()
    for _ in range(7):
        nodes = j.ui()
        n = next((m for m in nodes if rid and m.rid == rid), None) or (None if rid else j.find(what, nodes, True))
        if n and n.b[3] - n.b[1] > 24:
            j.tap_xy(n.cx, n.cy)
            time.sleep(3)
            return True
        j.swipe(w // 2, int(h * low), w // 2, int(h * high), 500)
        time.sleep(1.5)
    return False


def on_home(name):
    """The JoyBrush button on the home screen: the launcher puts a new one on the second page when the first is its own."""
    home()
    w, h, _ = j.pixels()
    for _ in range(3):
        n = next((m for m in j.ui() if m.text == "JoyBrush" and m.pkg != j.PKG), None)
        if n:
            break
        j.swipe(int(w * .85), h // 2, int(w * .15), h // 2, 300)
        time.sleep(2)
    j.shot(name)
    return n


def button_opens(name):
    n = on_home(name)
    if not j.check(bool(n), name + ": the button stands on the home screen"):
        return
    j.tap_xy(n.cx, n.cy)
    time.sleep(14)
    j.shot(name + "_opened")
    j.check("JoyBrushActivity" in top(), name + ": it opens JoyBrush: " + top()[-90:])


def kept_pictures():
    """The app's own file about its buttons; "" when it could not be read, which proves nothing."""
    said = j.sh("cat /data/data/%s/shared_prefs/shortcuts_prefs.xml" % j.PKG)
    return said if "<map" in said else ""


def is_installed(folder):
    """True when the very file from [folder] is the app on the phone."""
    with open(glob.glob(folder + "/*.apk")[0], "rb") as f:
        want = hashlib.sha256(f.read()).hexdigest()
    path = re.search(r"package:(\S+)", j.sh("pm path " + j.PKG))
    return bool(path) and want in j.sh("sha256sum " + path.group(1), 120)


def icons():
    for folder in ("apk-old", "apk"):
        if len(glob.glob(folder + "/*.apk")) != 1:
            return j.say("FAIL", "%s/ must hold one app: %s" % (folder, glob.glob(folder + "/*.apk")))
    j.adb("uninstall", j.PKG, timeout=90)
    if not j.check("package:" not in j.sh("pm path " + j.PKG), "nothing of the app is left from before"):
        return
    ok, said = install("apk-old", True)
    if not j.check(ok, "the older version installs fresh: " + said):
        return
    if not j.check(is_installed("apk-old") and not is_installed("apk"), "it is the older version, and another one than the new"):
        return
    was = version()
    first_run()
    # the older version passes for Notes, and a button of it wears the same picture
    go("com.fadcam.MainActivity", "--es open_overlay appearance")
    j.check(reach("On the home screen", "look_page_icon", .85, .6), "the older version has a choice of icons")
    j.check(reach("Notes", None, .85, .6), "Notes is tapped there")
    step("old_notes_chosen")
    if not j.check(launcher_ways() == ["com.fadcam.MainActivity.NotesIcon"], "the older version stands under Notes: %s" % launcher_ways()):
        return
    go("com.fadcam.MainActivity", "--ez open_shortcuts_widgets true")
    # the lobby lies under the page and has a JOYBRUSH of its own, which comes first in the tree: the page's is the last one
    w, h, _ = j.pixels()
    chosen = False
    for _ in range(5):
        mine = [n for n in j.ui() if "JoyBrush" in (n.text, n.desc) and n.b[3] - n.b[1] > 24]
        if mine:
            j.tap_xy(mine[-1].cx, mine[-1].cy)
            time.sleep(3)
            chosen = "Name: JoyBrush" in words()
        if chosen:
            break
        j.swipe(w // 2, int(h * .4), w // 2, int(h * .25), 500)
        time.sleep(1.5)
    step("old_joybrush_chosen")
    if not j.check(chosen, "the JoyBrush button is chosen on the page"):
        return
    j.check(reach("Picture", "home_page_picture", .85, .6), "its picture is opened")
    j.check(reach("Notes", None, .85, .6), "it gets the Notes picture")
    step("old_button")
    tap("Put it on the home screen", wait=4)
    j.shot("old_button_asks")
    tap("Add automatically", wait=4) or tap("Add to home screen", wait=4)
    if not j.check("iconRes_" in kept_pictures(), "the older version keeps the button's picture as a number"):
        return
    if not j.check(bool(on_home("old_home")), "the older version's button is on the home screen"):
        return
    hit = drawer("old_all_apps")
    j.check({n.text for n in hit} == {"Notes"}, "its home screen says Notes: %s" % [n.text for n in hit])
    j.sh("am force-stop " + j.PKG)
    ok, said = install("apk", False)
    if not j.check(ok, "the new version installs over the older one: " + said):
        return
    if not j.check(is_installed("apk"), "it is the new version that is on the phone now"):
        return
    j.say("INFO", "from %s to %s" % (was, version()))
    time.sleep(8)
    # the app has not been opened since
    j.check("iconRes_" in kept_pictures(), "what the older version kept came along")
    j.check(launcher_ways() == ["com.fadcam.MainActivity.NotesIcon"], "the way in that was on is still on, and alone: %s" % launcher_ways())
    hit = drawer("new_all_apps")
    # the launcher may show an app twice, among its suggestions too: that it is one way in is said above
    j.check(len({n.text for n in hit}) == 1 and hit[0].text.startswith("Joy Creator"), "it stands under our name: %s" % [n.text for n in hit])
    button_opens("new_home_before_start")
    j.sh("am force-stop " + j.PKG)
    hit = drawer("new_all_apps_again")
    if hit:
        j.tap_xy(hit[0].cx, hit[0].cy)
        time.sleep(14)
    step("new_opened_by_its_icon")
    j.check(bool(hit) and "MainActivity" in top() and "JoyFolderSetup" not in top(), "the icon opens the app, no first steps again: " + top()[-90:])
    time.sleep(8)
    now = kept_pictures()
    j.check(bool(now) and "iconRes_" not in now, "the picture's number is cleared away: " + now[-120:])
    button_opens("new_home")
    go("com.fadcam.MainActivity", "--es open_overlay appearance")
    step("new_appearance")
    said = words()
    j.check("Language" in said and "On the home screen" not in said, "the page is open and has no icon to choose: %s" % said[:20])
    j.crashes("the end")


{"refuse": refusals, "update": update, "offline": offline, "icons": icons}[MODE]()
j.say("INFO", "done: %(PASS)d pass, %(FAIL)d fail" % j.counts)
sys.exit(1 if j.counts["FAIL"] else 0)
