# W1-P012 (trim / fade several objects at once, one undo) and W1-P017 (Saved looks on the text drawer).
. "$HERE_LIB/lib_owed.sh"
through_intro; settle 3
ends() { project_json "$1" | python3 -c 'import json,sys; t=json.load(sys.stdin)["timeline"]; print([ (o["id"][-2:], o.get("startMs"), o.get("endMs"), {k:v for k,v in o.items() if "fade" in k.lower()}) for o in t.get("textOverlays",[])])'; }

seed_project TEST-p012 "TEST p012" "$three_titles"
open_studio TEST-p012
listing studio 90
shot p012_open
read -r L T R B <<< "$(bounds editor_timeline)"
echo "timeline box: $L $T $R $B"
if tap_text btn_select_mode >/dev/null 2>&1 && [ -n "${B:-}" ]; then
    settle 2; shot p012_select_on
    swipe $((L + 20)) $((B - 15)) $((R - 20)) $((T + 60)) 900; settle 2; shot p012_boxed
    # the list behind More (12-23: a hold picks now, it no longer opens a menu). Joybot moves beside the list, which can
    # keep the screen from being read: a stale read is thrown away and it is read again
    open_menu() {
        tap_text "Fade, trim, line up" >/dev/null || return 1
        settle 2; has_fresh "Trim selected"
    }
    if open_menu; then
        shot p012_menu; pass "P012 the batch menu offers Fade selected and Trim selected"
        echo "before: $(ends TEST-p012)"
        tap_text "Trim selected" >/dev/null; settle 2; shot p012_trim_dialog; listing trim_dialog 30
        tap_text "Trim the end" >/dev/null 2>&1; settle 2; shot p012_trim_amounts; listing trim_amounts 30
        tap_text "=1 s" >/dev/null 2>&1 || tap_text "1 s" >/dev/null 2>&1 || tap_text "1.0" >/dev/null 2>&1; settle 2
        tap_text "=OK" >/dev/null 2>&1 || tap_text "=Trim" >/dev/null 2>&1; settle 4; shot p012_trimmed
        echo "after trim: $(ends TEST-p012)"
        tap_text btn_undo >/dev/null 2>&1 || tap_text "=Undo" >/dev/null 2>&1; settle 4; shot p012_undone
        echo "after one undo: $(ends TEST-p012)"
        # fade all three together, then one undo (the selection stays after a batch step)
        if open_menu; then
            tap_text "Fade selected" >/dev/null; settle 2; shot p012_fade_side; listing fade_side 20
            tap_text "Fade in and out" >/dev/null 2>&1; settle 2; shot p012_fade_len; listing fade_len 20
            tap_text "0.5" >/dev/null 2>&1; settle 4; shot p012_faded
            echo "after fade: $(ends TEST-p012)"
            tap_text btn_undo >/dev/null 2>&1; settle 4
            echo "after fade undo: $(ends TEST-p012)"
        else shot p012_no_fade_menu; fi
    else shot p012_no_menu; fail "P012 no batch menu after boxing and holding"; fi
else fail "P012 no select button or timeline"; fi

seed_project TEST-p017 "TEST p017" "$three_titles"
open_studio TEST-p017
listing p017_start 120
# a title first: with the film picked, Text is too far along the row to see
adb shell input tap 540 1040; settle 2; tap_text tool_text >/dev/null 2>&1; settle 4; shot p017_text; listing p017_text 80
# the keyboard away, then the grip under the first rows (MORE) opens the rest
adb shell input keyevent 4; settle 2; adb shell input tap 540 460; settle 2
has "Saved looks" || { swipe 540 1900 540 1100 400; settle 2; }
shot p017_looks
if has "Saved looks"; then
    pass "P017 the text drawer has a Saved looks row"
    tap_text "Save look" >/dev/null 2>&1; settle 3; shot p017_name
    adb shell input text TESTlook; settle 4
    # Joybot moves on the question, so its words cannot be read: Keep by its place, over the keyboard
    tap_text "=Keep" >/dev/null 2>&1 || adb shell input tap 943 1420; settle 3; shot p017_saved
    # the drawer comes back folded: MORE again, the row of saved looks is under it
    has "TESTlook" || { adb shell input tap 540 460; settle 3; shot p017_more; listing p017_more 80; }
    has "TESTlook" && pass "P017 the saved look is a chip" || fail "P017 no chip after Keep"
else listing p017_after 80; fail "P017 no Saved looks row"; fi
