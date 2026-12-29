# The first export on a new phone, MusicScape never opened: its built-in looks are in the folder once, and the Library shows
# only the person's own work.
. "$HERE_LIB/lib_app.sh"
command -v ffmpeg >/dev/null || { sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg >/dev/null; }
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=640x360:rate=30" -f lavfi -i "sine=frequency=220" -t 6 \
    -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac /tmp/sky.mp4
adb shell mkdir -p /sdcard/Movies /sdcard/Documents/JoyCreatorTest
adb push /tmp/sky.mp4 "/sdcard/Movies/Evening sky.mp4" >/dev/null
adb shell "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Movies/Evening%20sky.mp4'" >/dev/null 2>&1
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
python3 - <<'PY'
import re, sys, time
sys.path.insert(0, "tools/cloud/emulator")
import jbout as j


def looks():
    said = j.sh("find /sdcard/Documents/JoyCreatorTest -name '*.vis.json'")
    return sorted(l.split("/")[-1].strip() for l in said.splitlines() if l.strip() and "trash" not in l.lower())


def press(n, wait):
    j.tap_xy(n.cx, n.cy)
    time.sleep(wait)


j.check(not looks(), "no looks in the folder before the export: %s" % looks()[:4])
vid = re.search(r"_id=(\d+)", j.sh("content query --uri content://media/external/video/media --projection _id:_display_name | grep Evening"))
j.sh("am force-stop " + j.PKG)
j.sh("am start -a android.intent.action.SEND -t video/mp4 --grant-read-uri-permission --eu android.intent.extra.STREAM "
     "content://media/external/video/media/%s -n %s/com.fadcam.joyfolder.studio.ShareInActivity" % (vid.group(1), j.PKG))
time.sleep(8)
n = j.find("Start a project with it")
if n:
    press(n, 14)
for w in ("Got it", "Not now"):
    n = j.find(w, None, True)
    if n:
        press(n, 1)
n = next((m for m in j.ui() if m.rid.endswith("btn_export")), None) or j.find("Export")
press(n, 4)
j.shot("export_sheet")
n = j.find("Export Now")
if not j.check(bool(n), "the export sheet is up"):
    sys.exit(1)
press(n, 1)
ran = False
for _ in range(60):
    on = "ExportService" in j.sh("dumpsys activity services " + j.PKG)
    if ran and not on:
        break
    ran = ran or on
    time.sleep(3)
j.check(ran, "the export ran in its own process")
last = -1
for _ in range(40):                                     # the copying out goes on after the film
    now = len(looks())
    if now and now == last:
        break
    last = now
    time.sleep(5)
every = looks()
twice = [f for f in every if f.endswith(" 2.vis.json")]
j.say("INFO", "looks in the folder: %d, second copies: %d %s" % (len(every), len(twice), twice[:4]))
j.check(len(every) > 20, "the built-in looks were copied out (else this proves nothing)")
j.check(not twice, "every look is there once")
j.sh("am force-stop " + j.PKG)
j.sh("am start -n %s/com.fadcam.MainActivity --es open_overlay library" % j.PKG)
time.sleep(14)
j.shot("library")
seen = [n.text for n in j.ui() if n.text]
names = [f[:-len(".vis.json")] for f in every]
j.check(not [s for s in seen if s in names], "the Library shows none of them as the person's work: %s" % seen[:24])
j.crashes("end")
sys.exit(1 if j.counts["FAIL"] else 0)
PY
