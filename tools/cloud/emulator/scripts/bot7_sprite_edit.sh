# BOT7-b: the create tree's twelfth bubble, "Sprite (edit one)". A sprite sheet is put in a project first (the sprite_fx
# assets: the Library lists it as "Stars", a sprite sheet), then Joybot in the lobby: Create something -> Sprite (edit one)
# -> "Which sheet?" -> Stars. It must land in Sprite Lab with that sheet open. No restart after the folder step (the 11-28
# runs were derailed by one). Results: $OUT/result.txt.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
# the room that opened, from the log (dumpsys' topResumedActivity line came back empty on this image, run 51044260919)
top() { adb logcat -d -s ActivityTaskManager:I | grep "START u0" | tail -1 | sed 's/.*cmp=//; s/ .*//'; }

A="$HERE_LIB/assets/sprite_fx"
P=files/faditor/projects/emu-sprite-fx-0001
adb shell am force-stop "$PKG"; settle 2
adb push "$A/project.json" /data/local/tmp/sfx_project.json >/dev/null
adb push "$A/sheet.png" /data/local/tmp/sfx_sheet.png >/dev/null
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/sfx_project.json $P/project.json && run-as $PKG cp /data/local/tmp/sfx_sheet.png $P/sheet.png"
launch_app; settle 8
through_intro; settle 4
tap_text "Got it" >/dev/null 2>&1; settle 2
shot lobby
dump lobby
python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "SPRITE SHEET" | grep -qv '^0$' \
    && res "setup: the Library lists the sprite sheet" || res "LOOK setup: no SPRITE SHEET line seen in the lobby"

# Joybot's orb is the round picture at the top right
tap_text "Joybot" >/dev/null 2>&1 || tap 1020 105
settle 4
wait_for "Create something" 25 >/dev/null
tap_text "Create something" >/dev/null 2>&1 || { shot no_create; res "FAIL: no Create something button"; exit 0; }
settle 3
found=0
for k in 0 1 2 3 4 5 6 7 8 9 10 11; do
    if tap_text "Sprite (edit one)" >/dev/null 2>&1; then found=1; break; fi
    swipe 900 1960 200 1960 300; settle 1      # the bubbles are a row that scrolls sideways
done
[ "$found" = 1 ] || { shot bubble_notfound; res "FAIL: the Sprite (edit one) bubble was not found"; exit 0; }
settle 3
shot asks
dump asks
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30 > "$OUT/asks.txt"
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "Which sheet" | grep -qv '^0$'; then
    res "PASS asks: Which sheet?"
else
    res "FAIL asks: no 'Which sheet?' (see asks.png)"
fi
tap_text "Stars" >/dev/null 2>&1 && res "answered: Stars" || { res "FAIL: no Stars choice"; shot no_choice; exit 0; }
# a room opened for the first time on the emulator is verified first: wait for Sprite Lab
landed=""
for k in $(seq 1 40); do
    t=$(top); case "$t" in *SpriteSheetEditor*) landed="$t"; break;; esac
    sleep 2
done
settle 4
shot lands
dump lands
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30 > "$OUT/lands.txt"
if [ -n "$landed" ]; then res "PASS lands in $landed"; else res "FAIL lands in $(top)"; fi
