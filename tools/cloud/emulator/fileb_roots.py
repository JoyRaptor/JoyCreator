"""FILE-b: work that used to live only inside the app comes into the Joy Creator folder, on a device: a finished TextLab export left in the
app's own folder, a saved caption style, a scene sent from Avatar Studio. Then the app is wiped, as an uninstall does, and it is all
still in the folder, once, and the caption style is back in the app. Emulator only, as root. python3 fileb_roots.py"""
import json
import sys
import time
from xml.sax.saxutils import escape

import jbout as j
from lobfirst import F, Person, fresh, library, to_lobby
from house import DATA, OUTSIDE

sh, check, shot, say = j.sh, j.check, j.shot, j.say
STYLE = {"id": "custom_test1", "label": "TEST glow", "base": -1, "active": -5317, "bold": True, "anim": "POP"}
DROP = "0123456789abcdef0123456789abcdef01234567.scene.json"
NAMES = {"the TextLab export": "TEST title film.mp4", "the caption style": "TEST glow.caption.json", "the scene": DROP}


def put(path, data, who):
    with open("/tmp/one", "wb") as f:
        f.write(data)
    d = path.rsplit("/", 1)[0]
    sh("mkdir -p '%s'" % d)
    j.adb("push", "/tmp/one", path)
    sh("chown -R %s:%s '%s'; restorecon -R '%s'" % (who, who, d, d))


def there(name):
    return [l for l in sh("find '%s' -name '%s'" % (F, name)).split("\n") if l.startswith("/")]


def walk():
    p = Person("roots")
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    fresh()
    to_lobby(p)
    sh("am force-stop " + j.PKG)
    time.sleep(2)
    who = sh("stat -c %U " + DATA + "/files").strip()
    for what, name in NAMES.items():
        check(not there(name), "before: %s is not in the folder" % what)
    put(DATA + "/shared_prefs/caption_styles.xml", ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"caption_custom_styles_v1\">%s</string></map>"
                                                    % escape(json.dumps([STYLE]))).encode(), who)
    put(DATA + "/files/avatar_scene_drops/" + DROP, b'{"format":"joy-scene","cast":[]}', who)
    sh("mkdir -p '%s/files/TextLab exports'" % OUTSIDE)
    j.adb("push", __file__.rsplit("/", 1)[0] + "/assets/edge_media/emu_clip.mp4", OUTSIDE + "/files/TextLab exports/" + NAMES["the TextLab export"])
    sh("chmod -R 777 '%s/files/TextLab exports'" % OUTSIDE)
    sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
    time.sleep(8)
    library()
    time.sleep(20)
    shot("library")
    for what, name in NAMES.items():
        got = there(name)
        check(len(got) == 1, "opening the Library puts %s in the folder (%s)" % (what, got))
    fresh()                         # as an uninstall: everything of the app's own is gone
    to_lobby(p)
    library()
    time.sleep(20)
    for what, name in NAMES.items():
        check(len(there(name)) == 1, "after the app was wiped: %s is still there, once (%s)" % (what, there(name)))
    check("custom_test1" in sh("cat %s/shared_prefs/caption_styles.xml" % DATA), "and the caption style is back in the app")
    j.crashes("roots")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        walk()
    except SystemExit:
        raise
    except Exception as e:
        import traceback
        traceback.print_exc()
        say("FAIL", "the walk itself stopped: %r" % e)
    j.finish()
