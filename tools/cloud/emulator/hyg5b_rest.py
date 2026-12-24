"""HYG5-b's last rows a machine can settle: the webcam bubble's own buttons fade away when left alone, and the Screenshot shortcut saves
a picture. Emulator only, as root. python3 hyg5b_rest.py"""
import sys
import time

import lobfirst as lf
import jbout as j
from lobfirst import F, Person, fresh, to_lobby

sh, check, shot, say = j.sh, j.check, j.shot, j.say
CAM = j.PKG + "/com.fadcam.fadrec.ui.FloatingWebcamService"


def bubble():
    """The bubble's own buttons that can be seen now."""
    j.sh("am broadcast -n %s/com.fadcam.debug.ViewTreeDumpReceiver --es out v.xml --ez all true" % j.PKG)
    x = j.adb("exec-out", "run-as", j.PKG, "cat", "files/viewtree/v.xml", raw=True).decode("utf-8", "replace")
    return [w for w in ("Make the webcam smaller", "Mirror left to right") if w in x], "webcam" in x.lower()


def pictures():
    return set(sh("find /sdcard '%s' -type f \\( -iname '*screenshot*' -o -ipath '*screenshots*' \\) 2>/dev/null" % F).split("\n")) - {""}


def walk():
    p = Person("rest")
    fresh()
    to_lobby(p)
    sh("appops set %s SYSTEM_ALERT_WINDOW allow; pm grant %s android.permission.CAMERA" % (j.PKG, j.PKG))
    print(sh("am startservice -n " + CAM))
    time.sleep(6)
    sh("am startservice -n %s -a com.fadcam.fadrec.WEBCAM_PLACE --es place top_left" % CAM)
    time.sleep(3)
    shot("bubble at rest")
    seen, there = bubble()
    if check(there, "the webcam bubble is up"):
        check(not seen, "at rest it shows no buttons (%s)" % seen)
        j.tap_xy(200, 300)
        time.sleep(1.5)
        shot("bubble touched")
        seen, _ = bubble()
        check(len(seen) == 2, "a touch brings its buttons (%s)" % seen)
        time.sleep(7)
        shot("bubble left alone")
        seen, there = bubble()
        check(there and not seen, "left alone they fade away, and the bubble stays (%s)" % seen)
    sh("am stopservice -n " + CAM)
    # the Screenshot shortcut
    sh("settings put secure enabled_accessibility_services %s/com.fadcam.service.FadRecScreenshotAccessibilityService; settings put secure accessibility_enabled 1" % j.PKG)
    time.sleep(4)
    j.key("KEYCODE_HOME")
    time.sleep(2)
    was = pictures()
    sh("logcat -c")
    sh("am start -n %s/com.fadcam.ScreenShotCaptureActivity" % j.PKG)
    time.sleep(8)
    new = pictures() - was
    print(sh("logcat -d | grep -i screenshot | tail -20"))
    shot("after the screenshot")
    check(len(new) == 1, "the Screenshot shortcut saves one new picture (%s)" % sorted(new))
    sh("settings delete secure enabled_accessibility_services")
    j.crashes("rest")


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
