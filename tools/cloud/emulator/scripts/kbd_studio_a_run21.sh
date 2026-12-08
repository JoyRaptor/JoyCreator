# Row 8 for real: only the sound carries captions, so the held track can only be the sound's. Upright then sideways,
# each proved by renaming and reading the saved project.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
python3 - /tmp/kbd_project.json <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
c = d["timeline"]["clips"][0]
for k in ("transcripts", "activeTranscript", "captionStyleId", "captionCenterX", "captionCenterY", "captionSizeFraction"):
    c.pop(k, None)
c["captionsEnabled"] = False
json.dump(d, open(sys.argv[1], "w"))
PY
adb push /tmp/kbd_project.json /data/local/tmp/kbd_project.json >/dev/null
prove() {
    adb shell input text ZZ; settle 1
    if [ "$ROT" = 1 ]; then adb shell input keyevent 66; settle 2; fi
    go "=Rename" 6
    adb shell "run-as $PKG cat files/faditor/projects/$PID_KBD/project.json" > "$OUT/after_$1.json"
    python3 - "$OUT/after_$1.json" "$1" <<'PY' | tee -a "$OUT/real.txt"
import json, sys
t = json.load(open(sys.argv[1]))["timeline"]
print(sys.argv[2], "clip tracks:", [b.get("label") for c in t["clips"] for b in c.get("captionBindings", [])])
print(sys.argv[2], "sound tracks:", [b.get("label") for c in t["audioClips"] for b in c.get("captionBindings", [])])
PY
}
run_rows "0" 08
prove up
run_rows "1" 08
prove side
cat "$OUT/real.txt"
