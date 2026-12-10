# W1-P057: a SpriteLab clip sends as a small moving GIF. A project holding a 4x4 star sheet with one saved clip
# ("Walk", ping-pong over cells 0-3, cell 1 held two ticks, 8 fps) is pushed into the app's storage; SpriteLab opens
# on that sheet, Clips > Walk > Send as GIF. Checks: the share sheet opens, and the GIF it shares is a real GIF with
# 6 frames (ping-pong mirrors without its ends), loops forever, and holds cell 1 for twice as long.
# Prints RESULT lines and "SPRITE_CLIP_GIF: n passed, m failed" (exit 1 when any failed).
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
A="$HERE_LIB/assets/sprite_fx"
through_intro
adb shell am force-stop "$PKG"; settle 2
python3 - "$A/project.json" /tmp/clipgif_project.json <<'PY'
import json, sys
p = json.load(open(sys.argv[1], encoding="utf-8"))
p["id"] = "emu-clip-gif-0001"; p["name"] = "Clip GIF test"
p["spriteSheets"][0]["presets"] = [{"id": "walk", "name": "Walk", "type": "pingpong", "fps": 8.0,
                                    "frames": [0, 1, 2, 3], "weights": [1, 2, 1, 1]}]
json.dump(p, open(sys.argv[2], "w", encoding="utf-8"))
PY
adb push /tmp/clipgif_project.json /data/local/tmp/cg_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/cg_sheet.png >/dev/null
P=files/faditor/projects/emu-clip-gif-0001
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/cg_project.json $P/project.json && run-as $PKG cp /data/local/tmp/cg_sheet.png $P/sheet.png"
adb shell "run-as $PKG rm -rf cache/clip-gif" >/dev/null 2>&1
adb shell am start -n "$PKG/com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity" \
    --es sprite_editor_project_id emu-clip-gif-0001 --es sprite_editor_sheet_id emu-stars >/dev/null
settle 10
shot spritelab_open
dump open
tap_text "Clips" >/dev/null 2>&1; settle 3
shot clips_section
tap_text "=Walk" >/dev/null 2>&1 || tap_text "Walk" >/dev/null 2>&1; settle 3
shot clip_picked
dump picked
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Send as GIF" | grep -qv '^0$'; then
    result "a picked clip shows Send as GIF" 1
else
    result "a picked clip shows Send as GIF" 0
fi
tap_text "Send as GIF" >/dev/null 2>&1; settle 6
shot share_sheet
dump share
TOP=$(adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | tr -d '\r')
echo "top: $TOP"
echo "$TOP" | grep -qiE "chooser|ResolverActivity|intentresolver" \
    && result "the share sheet opens" 1 || result "the share sheet opens ($TOP)" 0
adb shell "run-as $PKG ls -l cache/clip-gif" 2>&1
adb shell "run-as $PKG cat cache/clip-gif/Walk.gif" > "$OUT/Walk.gif" 2>/dev/null
ls -l "$OUT/Walk.gif" 2>&1
python3 - "$OUT/Walk.gif" <<'PY' | tee /tmp/clipgif_check.txt
import sys
d = open(sys.argv[1], "rb").read()
ok = d[:6] == b"GIF89a"
print("RESULT %s  Walk.gif is a GIF (%d bytes)" % ("PASS" if ok else "FAIL", len(d)))
if ok:
    w = d[6] | d[7] << 8; h = d[8] | d[9] << 8
    print("size %dx%d" % (w, h))
    print("RESULT %s  longest side is 240 px (%dx%d)" % ("PASS" if max(w, h) == 240 else "FAIL", w, h))
    print("RESULT %s  loops forever" % ("PASS" if b"NETSCAPE2.0" in d else "FAIL"))
    delays, i = [], 0
    while True:
        i = d.find(b"\x21\xf9\x04", i)
        if i < 0: break
        delays.append((d[i + 4] | d[i + 5] << 8) * 10); i += 8
    print("delays ms", delays)
    print("RESULT %s  6 frames, ping-pong without repeating its ends (%d)" % ("PASS" if len(delays) == 6 else "FAIL", len(delays)))
    want = [130, 250, 130, 130, 130, 250]   # 8 fps: 125 ms -> 13 cs, 250 ms -> 25 cs
    print("RESULT %s  cell 1 held twice as long, both ways %s" % ("PASS" if delays == want else "FAIL", delays))
PY
while read -r line; do
    case "$line" in
        "RESULT PASS"*) PASSN=$((PASSN+1)); ;;
        "RESULT FAIL"*) FAILN=$((FAILN+1)); ;;
    esac
done < <(grep '^RESULT' /tmp/clipgif_check.txt)
[ -s "$OUT/Walk.gif" ] || { FAILN=$((FAILN+1)); echo "RESULT FAIL  no GIF was written"; }
key 4; settle 2
adb logcat -d -t 400 | grep -E "FATAL|AndroidRuntime" | head -20
echo "SPRITE_CLIP_GIF: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
