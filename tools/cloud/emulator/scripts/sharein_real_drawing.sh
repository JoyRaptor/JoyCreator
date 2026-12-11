# DR4-c rest: a REAL Joy Brush drawing (written by Joy Brush itself, not a hand-made stub) shared into Joy Creator opens
# in Joy Brush. Joy Brush makes and saves a drawing here; the file is copied out, given a new drawing id (a copy of an
# already-listed drawing is kept but not listed, by design), shared back in the way another app does, and opened.
# Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
S=/sdcard/Android/data/$PKG/files/share_test
resumed() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity"; }
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 12
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"

# 1. Joy Brush makes a drawing and saves it to the folder
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 14
for k in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 && settle 2; tap_text "Not now" >/dev/null 2>&1 && settle 2; done
shot jb_new
for y in 700 900 1100; do adb shell input swipe 250 $y 850 $((y + 120)) 600; settle 1; done
settle 3; shot jb_drawn
key 3; settle 8    # Home: Joy Brush saves on leaving
adb shell am force-stop "$PKG"; settle 2
echo "== folder top:"; adb shell "ls -lp $F" | head -20
SRC=$(adb shell "ls $F" | tr -d '\r' | grep '\.joybrush$' | head -1)
echo "drawing written by Joy Brush: '$SRC'"
if [ -n "$SRC" ]; then echo "CHECK Joy Brush wrote a real drawing to the folder: PASS"; else echo "CHECK Joy Brush wrote a real drawing to the folder: FAIL"; fi

# 2. the copy another app would share: same drawing, new id and name
adb pull "$F/$SRC" /tmp/orig.joybrush >/dev/null 2>&1
python3 - <<'PY'
import json, zipfile, uuid
src = zipfile.ZipFile("/tmp/orig.joybrush")
names = src.namelist()
print("entries:", names[:12], "..." if len(names) > 12 else "")
doc = json.loads(src.read("document.json"))
print("document keys:", sorted(doc.keys())[:20])
old = doc.get("id")
doc["id"] = str(uuid.uuid4())
if "name" in doc: doc["name"] = "Shared dino"
print("id", old, "->", doc["id"])
with zipfile.ZipFile("/tmp/Shared dino.joybrush", "w") as out:
    for info in src.infolist():
        data = src.read(info.filename)
        if info.filename == "document.json":
            data = json.dumps(doc).encode("utf-8")
        zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        zi.compress_type = info.compress_type
        out.writestr(zi, data)
print("first entry:", zipfile.ZipFile("/tmp/Shared dino.joybrush").infolist()[0].filename,
      zipfile.ZipFile("/tmp/Shared dino.joybrush").infolist()[0].compress_type)
PY
adb shell mkdir -p "$S"
adb push "/tmp/Shared dino.joybrush" "$S/Shared dino.joybrush" >/dev/null
adb shell chmod -R a+rwx "$S"

# 3. shared in, then Open in Joy Brush
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" -a android.intent.action.SEND -t application/octet-stream \
    --eu android.intent.extra.STREAM "file://$S/Shared%20dino.joybrush" >/dev/null
settle 8
shot sharein_real
dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -20
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Open in Joy Brush" | grep -qv '^0$'; then echo "CHECK share-in offers Open in Joy Brush: PASS"; else echo "CHECK share-in offers Open in Joy Brush: FAIL"; fi
echo "== folder top after:"; adb shell "ls -p $F" | grep -i joybrush
if adb shell "ls $F" | tr -d '\r' | grep -q '^Shared dino.*\.joybrush$'; then echo "CHECK filed at the top of the folder by its name: PASS"; else echo "CHECK filed at the top of the folder by its name: FAIL"; fi
tap_text "Open in Joy Brush" >/dev/null 2>&1; settle 14
shot sharein_real_opened
resumed
if resumed | grep -q JoyBrushActivity; then echo "CHECK it opens in Joy Brush: PASS"; else echo "CHECK it opens in Joy Brush: FAIL"; fi
adb logcat -d | grep -E "FATAL|AndroidRuntime|ShareIn|DrawingLibrary|JbArchive|could not" | head -12
if adb logcat -d | grep -q "FATAL EXCEPTION"; then echo "CHECK no crash: FAIL"; else echo "CHECK no crash: PASS"; fi
dump; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -25
# Joy Brush logs the name of the drawing it opened (JoyBrushName "library name for <file>: <name>")
if adb logcat -d -s JoyBrushName:I | grep -q ": Shared dino$"; then echo "CHECK the shared drawing is the one open: PASS"; else echo "CHECK the shared drawing is the one open: FAIL"; adb logcat -d -s JoyBrushName:I | tail -3; fi
echo "script done"
