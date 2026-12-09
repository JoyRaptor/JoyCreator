# P060: SpriteLab's panes (Slice, Play, Clips, Out) turn with a sideways swipe on the bench, and a vertical swipe does not.
# SpriteLab opens on Slice (its "GRID & SLICING" group is on screen). A swipe LEFT must take it away (next pane), a swipe
# RIGHT must bring it back, and an UP swipe on the bench must leave the pane alone. Real swipes through adb input.
# Prints one RESULT line per check and "SPRITE_SWIPE: n passed, m failed" at the end (exit 1 when any failed).
. "$HERE_LIB/lib_app.sh"
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }

seed_picture_project || echo "seed_picture_project stopped early"
make_test_png /tmp/TestSheet.4x4.sprite.png
adb push /tmp/TestSheet.4x4.sprite.png /sdcard/Download/TestSheet.4x4.sprite.png >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/TestSheet.4x4.sprite.png >/dev/null 2>&1
PID=$(adb shell ls -t /data/data/$PKG/files/faditor/projects 2>/dev/null | tr -d '\r' | head -1)
echo "project: ${PID:-none}"
adb shell am start -n "$PKG/com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity" --es sprite_editor_project_id "$PID" >/dev/null
settle 6; dump sheet_picker
if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "TestSheet" | grep -qv '^0$'; then
    tap_text "Show roots" >/dev/null 2>&1; settle 2
    tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
fi
tap_text "TestSheet" >/dev/null 2>&1; settle 10
shot swipe_start

on_slice() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "GRID & SLICING" | grep -qv '^0$'; }

if on_slice; then result "SpriteLab opens on the Slice pane" 1; else result "SpriteLab opens on the Slice pane" 0; fi

# Swipe along the header row of the pane itself (a spot that is bench, not a control): from 85% to 15% of the width.
read -r HX HY <<< "$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "GRID & SLICING")"
echo "pane header at ${HX:-?},${HY:-?}"
SIZE=$(adb shell wm size | tr -d '\r' | grep -oE '[0-9]+x[0-9]+' | tail -1); W=${SIZE%x*}
L=$((W * 85 / 100)); R=$((W * 15 / 100))

# 1. A vertical swipe on the bench never turns the page.
adb shell input swipe "$HX" "$((HY + 120))" "$HX" "$((HY - 120))" 250; settle 2
if on_slice; then result "an up-swipe on the bench leaves the pane alone" 1; else result "an up-swipe on the bench leaves the pane alone" 0; fi
read -r HX HY <<< "$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "GRID & SLICING")"
[ -n "${HY:-}" ] || { adb shell input swipe "$HX" 600 "$HX" 900 250; settle 1; dump; read -r HX HY <<< "$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "GRID & SLICING")"; }
HY=${HY:-1500}
# The sideways swipes go through the blank bench under the last row of controls (about 83% down), which is empty on
# every pane; the Play pane has a preview thumbnail at the header's height that keeps drags for itself.
H=${SIZE#*x}; HY=$((H * 83 / 100))

# 2. Swipe LEFT: the next pane, so the Slice group is gone.
adb shell input swipe "$L" "$HY" "$R" "$HY" 250; settle 2; shot after_left
if on_slice; then result "a left swipe leaves Slice for the next pane" 0; else result "a left swipe leaves Slice for the next pane" 1; fi

# 3. Swipe RIGHT: back to Slice.
adb shell input swipe "$R" "$HY" "$L" "$HY" 250; settle 2; shot after_right
if on_slice; then result "a right swipe comes back to Slice" 1; else result "a right swipe comes back to Slice" 0; fi

adb logcat -d -t 400 | grep -E "FATAL|AndroidRuntime" | head -20
echo "SPRITE_SWIPE: $PASSN passed, $FAILN failed"
[ "$FAILN" = 0 ]
