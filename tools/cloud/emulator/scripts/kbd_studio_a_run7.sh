# Row 8 again, proving which clip's track was renamed; then the caption rows sideways.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 08
adb shell input text ZZ; settle 1; go "=Rename" 6
adb shell "run-as $PKG cat files/faditor/projects/$PID_KBD/project.json" > "$OUT/after_row08.json"
python3 - "$OUT/after_row08.json" <<'PY' | tee -a "$OUT/real.txt"
import json, sys
t = json.load(open(sys.argv[1]))["timeline"]
print("row08 clip tracks:", [b.get("label") for c in t["clips"] for b in c.get("captionBindings", [])])
print("row08 sound tracks:", [b.get("label") for c in t["audioClips"] for b in c.get("captionBindings", [])])
PY
run_rows "1" 07 08 09 10 11 12
cat "$OUT/real.txt"
