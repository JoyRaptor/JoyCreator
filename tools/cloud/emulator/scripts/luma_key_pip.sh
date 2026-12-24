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
# the PiP sits small in the picture's top right (its default place): chosen by its tape, its drawer by a double-tap on it
QX=$(( PX0 + (PX1 - PX0) * 75 / 100 )); QY=$(( PY0 + (PY1 - PY0) * 22 / 100 ))
seek 30
tap $(( (TX0 + TX1) / 2 )) $(( TY0 + (TY1 - TY0) * 45 / 100 )); settle 2     # the PiP's tape, under the playhead
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
shot pip_chosen
open_drawer $QX $QY || { say "FAIL the PiP's drawer did not open"; shot no_pip_drawer; finish; }
open_tab "Green screen" || open_tab "Chroma key" || open_tab "Key" || { say "FAIL no key tab"; dump no_key_tab; finish; }
settle 2
# measured with the drawer open (it moves the picture down): the PiP's own box inside the picture as it is now
pip_box() {
    picture_box
    local fx0=$PX0 fy0=$PY0 fx1=$PX1 fy1=$PY1
    PX0=$(( fx0 + (fx1 - fx0) * 58 / 100 )); PX1=$(( fx0 + (fx1 - fx0) * 88 / 100 ))
    PY0=$(( fy0 + (fy1 - fy0) * 8 / 100 )); PY1=$(( fy0 + (fy1 - fy0) * 36 / 100 ))
}
red_now() { pip_box; share_red "$(shot "$1" | sed 's/^shot \(.*\) (.*/\1/')"; }
B0=$(red_now key_before)
say "INFO red share in the PiP's box before the key: $B0 per thousand (box $PX0 $PY0 $PX1 $PY1)"
dump key_tab
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -iE "key|colour|dark|bright" | head -10 > "$OUT/key_tab_controls.txt"
tap_seen "Key out a colour" || say "FAIL no key switch"
settle 2
tap_seen "=Bright" || say "FAIL no Bright chip"
settle 4
B1=$(red_now key_bright)
pj > "$OUT/2_bright.json"
say "INFO saved after Bright: $(grep -o '"key[A-Za-z]*":[^,}]*' "$OUT/2_bright.json" | tr '\n' ' ')"
check "W1-P005 Bright: the red film shows through the cut-out bright parts (red $B0 -> $B1 per thousand)" "$([ "$B1" -ge $(( B0 + 80 )) ] && echo 1)"
tap_seen "=Dark" || say "FAIL no Dark chip"
settle 4
B2=$(red_now key_dark)
pj > "$OUT/3_dark.json"
say "INFO saved after Dark: $(grep -o '"key[A-Za-z]*":[^,}]*' "$OUT/3_dark.json" | tr '\n' ' ')"
check "W1-P005 Dark: the red shows through where the dark parts were (red $B0 -> $B2 per thousand)" "$([ "$B2" -ge $(( B0 + 40 )) ] && echo 1)"
check "W1-P005 Bright and Dark cut different parts ($B1 vs $B2 per thousand red)" "$([ "$B1" != "$B2" ] && echo 1)"
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_key'" >/dev/null; settle 3
finish
