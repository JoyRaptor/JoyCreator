# W1-P003 (12-22): a character's mouth follows the voice under it. A 12 s film, a spoken sound from 2 s, and Pip (his mouth has a drawing per sound; Topps moves only his chin) put on the film
# by Joybot's own tool. His "Lip sync to the voice" chip is tapped; judged from the saved project: his acting names that sound
# for the lips and his mouth lane changed; the mouth moves while the voice speaks and rests before it. Then the voice is moved
# 4 s later in its Move tab, and the mouth must be read again by itself and rest where the voice was.
. "$HERE_LIB/lib_app.sh"
. "$HERE_LIB/scripts/lib_studio_rows.sh"

need_ffmpeg
command -v espeak-ng >/dev/null || sudo apt-get install -y -qq espeak-ng >/dev/null 2>&1
command -v espeak-ng >/dev/null || { say "FAIL no speech maker on the runner"; finish; }
through_intro; settle 2
adb shell mkdir -p "$MEDIA"
film TEST_lB 12 440 || { say "FAIL no test film"; finish; }
espeak-ng -s 140 -w /tmp/v.wav "Hello there, my name is Pip. How are you today, my friend?"
ffmpeg -v error -i /tmp/v.wav -af "volume=1.5,apad" -t 4 -c:a aac -b:a 96k -y /tmp/TEST_lV.m4a && adb push /tmp/TEST_lV.m4a "$MEDIA/TEST_lV.m4a" >/dev/null
make_project rows_lips "$MEDIA/TEST_lB.mp4" "$MEDIA/TEST_lV.m4a" || { say "FAIL the door made no project"; finish; }
adb logcat -c
adb shell "am broadcast -n $PKG/com.fadcam.ui.faditor.ai.joybot.JoybotWriteProbe -e do studiotool -e tool studio_add_character -e project_id $PID --es args '{\"name\":\"Pip\"}'" >/dev/null
for k in 1 2 3 4 5 6 7 8 9 10; do settle 3; adb logcat -d -s JoybotProbe:I | grep -q "PROBE studiotool" && break; done
adb logcat -d | grep "PROBE studiotool" | cut -c1-400 | tee -a "$OUT/result.txt"
adb shell am force-stop "$PKG"; settle 1
pj > "$OUT/0_made.json"
python3 - "$OUT/0_made.json" "$OUT/1_set.json" <<'PY' || { say "FAIL no character in the project"; finish; }
import json, sys
p = json.load(open(sys.argv[1])); tl = p["timeline"]
c = [s for s in tl.get("spriteOverlays", []) if s.get("characterRef")]
assert len(c) == 1, len(c)
c[0]["startMs"] = 0; c[0]["endMs"] = 12000
tl["audioClips"] = [a for a in tl["audioClips"] if "TEST_lV" in json.dumps(a) or a.get("label", "").startswith("TEST")][:1] or tl["audioClips"][:1]
assert len(tl["audioClips"]) == 1
tl["audioClips"][0]["offsetMs"] = 2000
print("voice", {k: v for k, v in tl["audioClips"][0].items() if k in ("id", "label", "offsetMs")})
json.dump(p, open(sys.argv[2], "w"))
PY
put_project "$OUT/1_set.json"
# mouth <json> <from ms> <to ms>: how much the saved mouth lane moves there (max - min, thousandths), or "none"
mouth() { python3 - "$1" "$2" "$3" <<'PY'
import json, sys
s = json.load(open(sys.argv[1]))["timeline"]["spriteOverlays"][0]
t = s.get("characterTake"); t = json.loads(t) if isinstance(t, str) else t
def find(o):
    if isinstance(o, dict):
        if isinstance(o.get("mouth"), list): return o["mouth"]
        for v in o.values():
            r = find(v)
            if r is not None: return r
m = find(t or {})
if not m: print("none"); sys.exit()
fps = float(t.get("fps", 0)) or len(m) / 12.0
v = [float(x) for x in m[int(int(sys.argv[2]) * fps / 1000):int(int(sys.argv[3]) * fps / 1000)] if x is not None]
print(int(1000 * (max(v) - min(v))) if v else 0)
PY
}
sum_take() { python3 -c "import json,hashlib; s=json.load(open('$1'))['timeline']['spriteOverlays'][0]; print(hashlib.md5(json.dumps([s.get('characterTake'),0]).encode()).hexdigest()[:8])"; }
open_project || { say "FAIL no timeline"; shot no_timeline; finish; }
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
picture_box; seek 30
shot opened
tap $PX $PY; settle 2
drawer_up || dtap $PX $PY; settle 4
shot chosen; dump chosen
# the chip is in the frames palette, which comes up with the drawer
# (the chip row lies under the system bar a dump brings up, so its nodes have no box: the mouth chip is the sixth, at 405,2178)
for k in 1 2; do tap_text "=Got it" >/dev/null 2>&1; settle 1; done
dump chosen
grep -q "Lip sync to the voice" /tmp/ui.xml || { say "FAIL no Lip sync chip on the character"; shot no_chip; finish; }
settle 2; tap 405 2178; sleep 1; shot chip_tapped
for k in $(seq 1 30); do settle 4; [ -n "$(field "tl['spriteOverlays'][0].get('characterActing') or ''")" ] && break; done
settle 6
shot lips_done
pj > "$OUT/2_lips.json"
VID=$(field "tl['audioClips'][0]['id']")
ACT=$(field "tl['spriteOverlays'][0].get('characterActing')")
say "INFO acting: $(echo "$ACT" | cut -c1-300)"
check "W1-P003 the character's lips follow the sound under it ($VID)" "$(echo "$ACT" | grep -q "$VID" && echo "$ACT" | grep -q "lips" && echo 1)"
M0=$(mouth "$OUT/2_lips.json" 0 1700); M1=$(mouth "$OUT/2_lips.json" 2000 5500); M2=$(mouth "$OUT/2_lips.json" 7000 11500)
check "W1-P003 the mouth moves while the voice speaks ($M1) and rests before ($M0) and after ($M2)" "$([ "$M1" -gt 100 ] && [ "$M0" -lt 60 ] && [ "$M2" -lt 60 ] && echo 1)"
# (the first voice says a wide "Aa" at 5.0 s and nothing at 6.4 s, the lane's own frames 150 and 192; the emulator's film
# and character come seconds after the clock, so each picture waits)
for f in 42 54; do seek $f; settle 8; say "INFO picture at $(clock_ms) ms"; settle 5; shot "mouth_at_$f"; done

# the voice 4 s later: its Move tab, Start here at ~6 s
tap 1024 1964; settle 2     # the character's cell panel (its own Close): it lies over the voice's row
for k in 1 2 3; do drawer_up || break; key KEYCODE_BACK; settle 2; done
shot panels_closed
seek 35
for f in 85 78 92 70; do
    y=$(( TY0 + (TY1 - TY0) * f / 100 ))
    hold $(( (TX0 + TX1) / 2 )) $y 1100; settle 4
    drawer_up && { dump try; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -qi "sound" && break; key KEYCODE_BACK; settle 2; }
done
shot sound_drawer
if move_tab; then
    seek 50
    press "Start here: slide" voice_moved
    for k in $(seq 1 20); do settle 4; pj > "$OUT/3_moved.json"; [ "$(sum_take "$OUT/3_moved.json")" != "$(sum_take "$OUT/2_lips.json")" ] && break; done
    O=$(field "tl['audioClips'][0]['offsetMs']")
    M1=$(mouth "$OUT/3_moved.json" 2000 $(( O - 300 ))); M2=$(mouth "$OUT/3_moved.json" $O $(( O + 3500 )))
    check "W1-P003 the voice moved to $O ms and the mouth was read again: it rests where the voice was ($M1) and moves with it now ($M2)" "$([ "$O" -gt 4500 ] && [ "$M1" -lt 60 ] && [ "$M2" -gt 100 ] && echo 1)"
    shot after_move
else say "FAIL no Move tab on the voice"; fi
adb shell am start -n "$DOOR" -e room studio-cleanup-test --es project "'TEST rows_lips'" >/dev/null; settle 3
finish
