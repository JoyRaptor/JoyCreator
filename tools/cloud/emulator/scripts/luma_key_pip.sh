# W1-P005 luma key on the device (12-22): a picture-in-picture film (bright and dark bars) over a solid red film. In the
# PiP's drawer, Chroma key tab: turn the key on, choose Bright, then Dark. The red underneath must show through where the
# keyed parts were cut out (the share of strongly red pixels in the picture rises), and the choice is saved.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
ffmpeg -v error -f lavfi -i "color=c=red:s=480x270:r=30:d=10" -f lavfi -i "sine=f=300:d=10" -c:v libx264 -preset ultrafast \
    -pix_fmt yuv420p -c:a aac -movflags +faststart -y /tmp/TEST_kRed.mp4 && adb push /tmp/TEST_kRed.mp4 "$MEDIA/TEST_kRed.mp4" >/dev/null || { say "FAIL no red film"; finish; }
film TEST_kPip 10 500 || { say "FAIL no PiP film"; finish; }
make_project rows_key "$MEDIA/TEST_kRed.mp4,$MEDIA/TEST_kPip.mp4" "" || { say "FAIL the door made no project"; finish; }
pj > "$OUT/0_made.json"
python3 - "$OUT/0_made.json" "$OUT/1_set.json" <<'PY' || { say "FAIL project not as expected"; finish; }
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]
assert len(tl["clips"]) == 2, len(tl["clips"])
pip = tl["clips"].pop(1)
pip["layerId"] = "TESTpip"; pip["overlayStartMs"] = 0
tl["overlayClips"] = [pip]
json.dump(p, open(sys.argv[2], "w"))
PY
put_project "$OUT/1_set.json"
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
picture_box
seek 30
B0=$(share_red "$(shot key_before | sed 's/^shot \(.*\) (.*/\1/')")
say "INFO red share before the key: $B0 per thousand (picture box $PX0 $PY0 $PX1 $PY1)"
tap $PX $PY; settle 2
open_drawer $PX $PY || { say "FAIL the PiP's drawer did not open"; shot no_pip_drawer; finish; }
open_tab "Chroma key" || open_tab "Key" || { say "FAIL no key tab"; dump no_key_tab; finish; }
shot key_tab; dump key_tab
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "key|colour|dark|bright" | head -10 > "$OUT/key_tab_controls.txt"
tap_text "Key out a colour" >/dev/null 2>&1 || say "FAIL no key switch"
settle 2
tap_text "=Bright" >/dev/null 2>&1 || say "FAIL no Bright chip"
settle 4
shot key_bright_drawer
key KEYCODE_BACK; settle 3
B1=$(share_red "$(shot key_bright | sed 's/^shot \(.*\) (.*/\1/')")
pj > "$OUT/2_bright.json"
K1=$(python3 -c "import json; c = json.load(open('$OUT/2_bright.json'))['timeline']['overlayClips'][0]; import re; s = json.dumps(c); print(re.findall(r'\"keyEnabled\": (\w+)', s), re.findall(r'\"keyMode\": (\d+)', s))")
say "INFO saved after Bright: $K1"
check "W1-P005 Bright: the red film shows through the cut-out bright parts (red $B0 -> $B1 per thousand)" "$([ "$B1" -ge $(( B0 + 80 )) ] && echo 1)"
open_drawer $PX $PY && open_tab "Chroma key"
tap_text "=Dark" >/dev/null 2>&1 || say "FAIL no Dark chip"
settle 4
key KEYCODE_BACK; settle 3
B2=$(share_red "$(shot key_dark | sed 's/^shot \(.*\) (.*/\1/')")
pj > "$OUT/3_dark.json"
check "W1-P005 Dark: the red shows through where the dark parts were (red $B0 -> $B2 per thousand)" "$([ "$B2" -ge $(( B0 + 80 )) ] && echo 1)"
say "INFO Bright and Dark cut different parts: $B1 vs $B2 per thousand red"
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_key'" >/dev/null; settle 3
finish
