# STU-1tl on a build BEFORE the fix: when Studio cuts a film's end off as it opens a project, does the Joy Creator folder
# keep the whole one under Earlier versions? The project is in the folder at 75 s first, then opened and cut to 60.
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=640x360:rate=30 -t 75 -c:v libx264 -preset ultrafast -pix_fmt yuv420p \
    -g 75 -keyint_min 75 -sc_threshold 0 -movflags +frag_keyframe+empty_moov+default_base_moof $M/pieces.mp4
proj TEST-whole '{"clips":[c("pieces",75000)]}'
choose_folder || echo "choose_folder stopped early"
settle 15
ends() {   # every copy of the project in the folder, with where its clip ends
    adb shell "find /sdcard/Documents/JoyCreatorTest -name '*TEST whole*'" | tr -d '\r' | while read -r f; do
        adb pull "$f" /tmp/one >/dev/null 2>&1 </dev/null
        python3 - "$f" <<'PY'
import json, re, sys, zipfile
try:
    if zipfile.is_zipfile("/tmp/one"):
        z = zipfile.ZipFile("/tmp/one"); b = z.read([n for n in z.namelist() if n.endswith(".json")][0]).decode()
    else: b = open("/tmp/one", encoding="utf-8", errors="replace").read()
    print("version" if "/Versions/" in sys.argv[1] else "current", re.search(r'"outPointMs"\s*:\s*(\d+)', b).group(1), sys.argv[1].split("/")[-1])
except Exception as e: print("unread", sys.argv[1], e)
PY
    done; }
echo "--- before opening"; ends | tee "$OUT/before.txt"
grep -q "^current 75000" "$OUT/before.txt" && say "PASS the folder has the project at 75 s" || say "FAIL the folder has no whole project: this run says nothing"
adb logcat -c
open_studio TEST-whole; settle 12; shot opened
adb logcat -d | grep -q "Duration correction (shorter)" && say "PASS this build cuts it" || say "FAIL this build does not cut it: this run says nothing"
tap_text tool_text >/dev/null 2>&1; settle 4; key 4; settle 3; key 4; settle 8     # any edit: the cut project is saved
key KEYCODE_BACK; settle 10; shot closed
echo "--- after"; ends | tee "$OUT/after.txt"
grep -q "^current 60000" "$OUT/after.txt" && say "PASS the folder's project is cut to 60 s now" || say "FAIL the folder's project was not saved cut"
grep -q "^version 75000" "$OUT/after.txt" && say "PASS the whole one is kept under Earlier versions" || say "FAIL no earlier version holds the whole one"
calm "the whole walk"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
