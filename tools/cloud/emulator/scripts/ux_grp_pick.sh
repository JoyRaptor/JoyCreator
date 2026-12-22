# UX-GRP-a: one picked set on the timeline and the picture; film clips, titles and a sound move as one, one Undo.
. "$HERE_LIB/lib_owed.sh"
. "$HERE_LIB/lib_pick.sh"
through_intro; settle 3
pick_assets
P=TEST-grp
seed_project $P "TEST grp" "$(pick_timeline 0)"
park $P; shot open
START="ABCD s=6200 t2=3500 t3=6500"
undo() { tap_text btn_undo >/dev/null 2>&1; }

# 1. the button, then taps on two film clips
tap_text btn_select_mode >/dev/null; settle 2; shot select_on
check "picking starts with a hint" "$(picked)" "Tap things to pick them"
timeline_box; find_film
tap "$X_B" "$FILM_Y"; settle 1; tap "$X_C" "$FILM_Y"; settle 1; shot two_clips
check "two film clips picked" "$(picked)" "2 picked"

# 2. drag them past the last clip: what sits on them goes too, one Undo brings it all back
mid_shot dragging_film "$X_B" "$FILM_Y" $((X_B + X_C - X_B)) "$FILM_Y"; shot moved_film
check "two clips past the last one" "$(state $P)" "ADBC s=9200 t2=6500 t3=9500"
undo; settle 3; shot undone
check "one Undo" "$(state $P)" "$START"
tap_text btn_redo >/dev/null 2>&1; settle 2
check "Redo" "$(state $P)" "ADBC s=9200 t2=6500 t3=9500"
undo; settle 3
check "Undo again" "$(state $P)" "$START"

# 3. a box over everything, then Done
timeline_box; find_film
swipe $((TR - 12)) $((TB - 12)) $((TL + 12)) $((FILM_Y - 60)) 1500; settle 2; shot boxed; echo "boxed: $(picked)"
tap_text "Done picking" >/dev/null; settle 2; shot done_picking; check "Done ends it" "$(picked)" ""

# 4. on the picture: the playhead over B, pick the title and the film, drag both
tap_text btn_select_mode >/dev/null; settle 2; shot picture_start
read -r VL VT VR VB <<< "$(bounds player_container)"; echo "picture: $VL $VT $VR $VB"
echo "before: $(places $P)"
CX=$(((VL + VR) / 2)); TY=$((VT + (VB - VT) * 30 / 100)); FY=$((VT + (VB - VT) * 85 / 100))
tap $CX $TY; settle 1; echo "title: $(picked)"; tap $CX $FY; settle 1; shot picture_two
check "a title and the film on the picture" "$(picked)" "2 picked"
mid_shot dragging_picture $CX $TY $((CX + 80)) $((TY + 60)); shot picture_moved
echo "after: $(places $P)"
undo; settle 3; echo "after one undo: $(places $P)"; shot picture_undone

# an ordinary first change to a film clip, nothing picked: does its picture go black for a moment as well?
no_crash; park $P; adb logcat -c
tap_text "=Flip" >/dev/null; settle 2; tap_text "=Flip Horizontal" >/dev/null; for i in 1 2 3 4 5; do shot flip_$i; done; settle 2; shot flip_done
echo "flip: $(adb logcat -d | grep -c 'live FX preview engaged') start of the effects engine"
park $P; undo; settle 3; [ -n "$(picked)" ] || { tap_text btn_select_mode >/dev/null; settle 2; tap $CX $TY; settle 1; }

# 5. how it works: the settings, and the buttons by the thumb
hold_text btn_select_mode 900; settle 2; shot settings
tap_text "By the thumb" >/dev/null; settle 1; tap_text "Picks it" >/dev/null; settle 1; shot settings_changed
key 4; settle 2; shot bar_by_thumb
key 4; settle 2; check "Back leaves picking" "$(picked)" ""
timeline_box; find_film
hold "$X_C" "$FILM_Y" 1000; settle 2; shot hold_picks; check "holding a clip picks it" "$(picked)" "1 picked"

# 6. delete that clip from the buttons, then Undo
tap_text "Delete what is picked" >/dev/null; settle 2; shot delete_ask
tap_text "=Delete" >/dev/null 2>&1; settle 3; shot deleted
tap_text "Keep" >/dev/null 2>&1; settle 2
echo "deleted: $(state $P)"
undo; settle 3; echo "undone once: $(state $P)"; shot delete_undone

# back to how it starts, so what runs next sees the defaults
hold_text btn_select_mode 900; settle 2; tap_text "Above it" >/dev/null; settle 1; tap_text "Opens its drawer" >/dev/null; settle 1; shot settings_default; back $P

# 7. forty things
seed_project TEST-grp40 "TEST grp40" "$(pick_timeline 40)"
park TEST-grp40; shot forty_open
frames() { adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames|Janky frames:|50th|90th|99th" | sed "s/^/$1: /"; }
# the measure to hold the drag against: the same finger, scrubbing, nothing picked
adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
adb shell input swipe $((TR - 160)) $((TT + 62)) $((TR - 360)) $((TT + 62)) 4000; frames scrub; settle 2
park TEST-grp40
tap_text btn_select_mode >/dev/null; settle 2; timeline_box
swipe $((TR - 12)) $((TB - 12)) $((TL + 12)) $((TT + 110)) 1500; settle 2; shot forty_boxed; echo "forty: $(picked)"
adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
find_film
[ -n "${FILM_Y:-}" ] && mid_shot forty_dragging "$X_B" "$FILM_Y" $((X_B + 200)) "$FILM_Y"
frames drag
shot forty_moved
no_crash
echo "script done"
