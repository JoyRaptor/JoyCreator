"""FIRST10-a: opening the app, a room, and putting it away does not start the recorder; Capture still brings it up, and a
take hears the app go away and come back. Emulator only. python3 quiet_open.py"""
import sys
import time

import jbout as j
from lobfirst import F, Person, fresh, to_lobby

sh, check = j.sh, j.check


def recorder():
    return "RecordingService" in "".join(l for l in sh("dumpsys activity services " + j.PKG).split("\n") if "ServiceRecord" in l and ".services.RecordingService" in l)


def walk():
    p = Person("quiet")
    sh("rm -rf '%s'; mkdir -p '%s'" % (F, F))
    fresh()
    to_lobby(p)
    time.sleep(3)
    check(not recorder(), "the lobby is open and the recorder was not started")
    sh("am start -n %s/com.fadcam.ui.RoomDoorActivity -e room library" % j.PKG)
    time.sleep(5)
    check(not recorder(), "nor in the Library")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    check(not recorder(), "nor when the app is put away")
    for perm in ("CAMERA", "RECORD_AUDIO"):
        sh("pm grant %s android.permission.%s" % (j.PKG, perm))
    sh("am start -n %s/com.fadcam.ui.RoomDoorActivity -e room capture" % j.PKG)
    time.sleep(10)
    j.shot("capture")
    check(recorder(), "Capture brings the recorder up")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(4)
    sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
    time.sleep(8)
    j.shot("capture_again")
    check(recorder(), "away and back: Capture's recorder is up again")
    sh("am start -n %s/com.fadcam.RecordingStartActivity" % j.PKG)
    time.sleep(8)
    sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
    time.sleep(4)
    sh("logcat -c")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(4)
    check(recorder() and "Received ACTION_APP_BACKGROUND" in sh("logcat -d"), "put away during a take: it goes on, and the recorder is told")
    sh("am start -n %s/com.fadcam.MainActivity" % j.PKG)
    time.sleep(5)
    check("Received ACTION_APP_FOREGROUND" in sh("logcat -d"), "back during the take: the recorder is told")
    j.shot("back_during_take")
    sh("am start -n %s/com.fadcam.RecordingStopActivity" % j.PKG)
    time.sleep(8)
    j.crashes("quiet")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    try:
        walk()
    except SystemExit:
        raise
    except Exception as e:
        import traceback
        traceback.print_exc()
        j.say("FAIL", "the walk itself stopped: %r" % e)
    j.finish()
