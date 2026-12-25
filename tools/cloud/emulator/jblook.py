"""Joybot's look (P066): picked in his settings, worn in the lobby, the chat, the camera's page and a pop-up.

  python3 jblook.py    Emulator only: it wipes the app.
"""
import os
import sys
import time

sys.argv[1:] = ["look"]
import libhunt as h
import libmess as m
import libsmall as small
import jbout as j

F, sh, say, check, shot, find, tap_xy = m.F, m.sh, m.say, m.check, m.shot, m.find, m.tap_xy
CHAT = "am start -W -n %s/com.fadcam.ui.faditor.ai.ChatAssistantActivity --es chat_room LOBBY" % j.PKG
KEPT = "run-as %s cat shared_prefs/joybot_look.xml" % j.PKG


def settings():
    """Joybot's settings, opened as the Settings row "AI and Joybot" opens them."""
    m.shut()
    sh(CHAT + " --ez chat_open_settings true")
    time.sleep(14)


def everywhere(look):
    m.shut()
    sh("am start -W -n %s/com.fadcam.MainActivity" % j.PKG)
    time.sleep(12)
    shot(look + " lobby")
    m.shut()
    sh(CHAT)
    time.sleep(12)
    shot(look + " chat")
    for kind in ("delete", "error"):
        m.shut()
        sh("logcat -c; am start -W -n %s/com.fadcam.ui.dialogkit.DialogBenchActivity --es kind %s" % (j.PKG, kind))
        time.sleep(14)
        shot("%s pop-up %s" % (look, kind))
    m.alive(look)


def main():
    m.start("Joybot's look")
    everywhere("as shipped")
    settings()
    n = small.reach("settings", "Line drawing")
    shot("the picker")
    check(bool(find("Clay", None, True)) and not find("Your own", None, True), "picker: his two looks, and none of one's own when there is no sheet")
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(2)
    shot("line drawing picked")
    check("DRAWN" in sh(KEPT), "picker: the line drawing is kept")
    everywhere("line drawing")

    # A sheet of one's own (the shipped art stands in for it)
    os.makedirs("/tmp/own/Joybot", exist_ok=True)
    from PIL import Image
    src = os.path.join(os.environ.get("GITHUB_WORKSPACE", "."), "app/src/main/res/drawable-xxxhdpi/joybot_smile.png")
    one = Image.open(src).convert("RGBA").resize((180, 282))
    two = Image.new("RGBA", (360, 282))
    two.paste(one, (0, 0))
    two.paste(one, (180, 0))
    two.save("/tmp/own/Joybot/joybot.png")
    open("/tmp/own/Joybot/joybot.sprite.json", "w").write(
        '{"cols":2,"rows":1,"fps":4,"presets":[{"name":"idle","frames":[0,1],"weights":[1,1],"fps":4,"type":"loop"}]}')
    j.adb("push", "/tmp/own/.", F + "/")
    settings()
    small.reach("settings", "Line drawing")
    shot("with a sheet of one's own")
    n = small.reach("settings", "Clay")
    if n:
        tap_xy(n.cx, n.cy)
        time.sleep(2)
    check("CLAY" in sh(KEPT), "picker: back to clay is kept")
    everywhere("clay again")


sys.stdout.reconfigure(encoding="utf-8")
try:
    main()
except Exception as e:      # a fault in the walk is not a fault in the app: say which it is
    import traceback
    traceback.print_exc()
    say("FAIL", "the walk itself stopped: %r" % e)
    shot("walk_stopped")
j.finish()
