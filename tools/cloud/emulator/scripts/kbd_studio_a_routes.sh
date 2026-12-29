# The way to each text box (sourced).
swipe_up_sheet() { if [ "$ROT" = 1 ]; then swipe 1100 850 1100 300 500; else swipe 540 1850 540 1000 500; fi; settle 2; }
got_it() { if has "=Got it"; then tap_text "=Got it"; settle 2; fi; }
# find a node of a list and, if it is not in sight, slide the sheet up until it is (3 tries)
seek() { local i; for i in 1 2 3 4; do has "$1" && return 0; swipe_up_sheet; done; return 1; }

# ── export (the sound file is taken away: see explore2) ──
export_open() {
    adb shell am force-stop "$PKG"
    adb shell "run-as $PKG rm files/faditor/projects/$PID_KBD/tone.wav"
    settle 2
    adb shell am start -n "$EDITOR" --es faditor_project_id "$PID_KBD" >/dev/null; settle 6
    adb shell settings put system user_rotation 0; settle 1; adb shell settings put system user_rotation "$ROT"; settle 5
    got_it
    go "=OK" 2; has "=Done" && go "=Done" 2
    go "btn_export" 5
}
r03() { export_open; }
r04() { export_open && seek "Export single frame" && go "Export single frame" 2 && { has "=Cancel" || swipe_up_sheet; BOXN=1; if [ "$(box_count)" -lt 2 ]; then BOXN=0; fi; true; }; }
r05() { export_open && seek "=Custom" && go "=Custom" 2 && { BOXN=1; if [ "$(box_count)" -lt 3 ]; then BOXN=0; fi; true; }; }
box_count() { dump >/dev/null; grep -o 'class="android.widget.EditText"' /tmp/ui.xml | wc -l; }

# ── solid colour: the colour picker's numbers, then the length box ──
solid_open() { tool tool_add_asset && seek "Solid colour" && go "Solid colour" 3; }
r36() { solid_open && go "Type an exact opacity" 3; }
r36h() { solid_open && go "=Type an exact number" 3; }
r18() { solid_open && go "Set this colour" 3; }

# ── title drawer ──
text_drawer() { tl_hold text; got_it; has "Tap to name this item"; }
r24() { text_drawer && go "Tap to name this item" 3; }
# the drawer opens as a short peek: its MORE handle opens the rest, where the shadow direction number is
r13() {
    text_drawer || return 1
    if [ "$ROT" = 0 ]; then adb shell input tap 540 441; settle 4; fi
    shot more_$ROT
    if [ "$ROT" = 1 ]; then swipe 1900 800 1900 250 900; settle 3; shot more_scrolled_$ROT; fi
    go "=0°" 3
}

# ── captions ──
cap_open() { tl_hold cc; got_it; has "Save as my style" || has "=Fit"; }
r11() { cap_open && seek_drawer "Save as my style" && go "Save as my style" 3; }
r12() { cap_open && seek_drawer "Import style from text" && go "Import style from text" 3; }
r09() { cap_open && go "=Fit" 3 && go "Words per caption" 3; }
r10() { cap_open && go "=Fit" 3 && { tap_text "=Max lines" 1; settle 3; }; }
r07() { cap_open && { hold_pill; settle 3; has "Rename"; }; }
r08() { tl_tap sound 2; got_it; tool tool_captions; settle 2; hold_pill; settle 3; has "Rename"; }
# hold the first track pill in the caption drawer's head (its name is its description)
hold_pill() {
    local xy
    dump >/dev/null
    xy=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.get("content-desc") in ("Captions", "Voice") and n.get("clickable") == "true":
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if y0 < 110:
            print((x0 + x1) // 2 - 30, (y0 + y1) // 2)
            break
PY
)
    [ -n "$xy" ] || return 1
    hold $xy 1200
}
seek_drawer() { has "$1" && return 0; return 1; }

# ── transcript panel ──
tx_open() { tool tool_transcript && settle 3 && has "transcript_view"; }
# the grab rail of the first paragraph, and the first word: read off the panel's own box
tx_xy() {
    dump >/dev/null
    python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.get("resource-id", "").endswith("/transcript_view"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        print(*({"rail": (x0 + 18, y0 + 70), "word": (x0 + 90, y0 + 40), "label": (x0 + 190, y0 + 55)}[sys.argv[2]]))
        break
PY
}
r14() { tx_open || return 1; local r w; r=$(tx_xy rail); w=$(tx_xy label);adb shell "input tap $r & sleep 0.12; input tap $r"; settle 2; shot tx_collapsed_$ROT; adb shell input tap $w; settle 3; has "Rename paragraph"; }
r15() { tx_open || return 1; adb shell input tap $(tx_xy rail); settle 1; go "=Speaker" 3; }
r06() { tx_open || return 1; local w; w=$(tx_xy word); hold $w 900; settle 4; got_it; go "word_scrub_timestamp" 3; }
version_menu() { tx_open && { dump >/dev/null; hold_text "● " 1200; settle 3; has "Import timestamped"; }; }
r16() { version_menu && go "Import timestamped" 3; }
r34() { version_menu && go "Rename" 3; }

# ── sound drawer, Move tab ──
move_tab() {
    local i
    tl_double sound; got_it
    for i in 1 2 3; do
        if tap_drawer_tab Move; then return 0; fi
        if [ "$ROT" = 1 ]; then swipe 1550 38 1200 38 600; else swipe 520 38 220 38 600; fi
        settle 2
    done
    return 1
}
tap_drawer_tab() {
    local xy
    dump >/dev/null
    xy=$(python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.get("content-desc") == sys.argv[2] and n.get("clickable") == "true":
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if y0 < 110 and x1 - x0 > 40:
            print((x0 + x1) // 2, (y0 + y1) // 2)
            break
PY
)
    [ -n "$xy" ] || return 1
    adb shell input tap $xy; settle 3; return 0
}
r20() { move_tab && go "Type a time" 3; }
r01() { go "=Keyboard check" 3; }

# the object menu: only a cross-fade opens it; with it open, tapping the title on the timeline moves the menu to the
# title, whose time readout is the box (needs xf_seed before)
r19() {
    adb shell input tap 788 2016; settle 3; shot xf_open_$ROT
    adb shell input tap 700 1578; settle 3
    has "Type a time to jump" || { swipe 540 2175 540 1300 700; settle 2; }
    shot xf_retarget_$ROT
    go "Type a time to jump" 3
}

# ── title drawer, the look rows ──
tap_drawer_effects() {
    local xy
    dump >/dev/null
    xy=$(python3 - /tmp/ui.xml <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.get("content-desc") == "Effects" and n.get("clickable") == "true":
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if 110 < y0 < 300:
            print((x0 + x1) // 2, (y0 + y1) // 2)
            break
PY
)
    [ -n "$xy" ] || return 1
    adb shell input tap $xy; settle 3
}
# a second sound lane and a cross-fade between the two (replaces the project the next "fresh" copies)
xf_seed() {
    python3 - /tmp/kbd_project.json /tmp/kbd_xf.json <<'PY'
import copy, json, sys
d = json.load(open(sys.argv[1]))
tl = d["timeline"]
b = copy.deepcopy(tl["audioClips"][0])
b.update(id="kbd-audio-2", label="Tone two", layerId="kbd-lane-2", offsetMs=0)
for k in ("transcripts", "activeTranscript"):
    b.pop(k, None)
b["captionsEnabled"] = False
tl["audioClips"].append(b)
tl["audioCrossfades"] = [{"id": "kbd-xf", "lowerLaneId": "kbd-lane-2", "startMs": 1000, "endMs": 4000, "toLaneAbove": True}]
json.dump(d, open(sys.argv[2], "w"))
PY
    adb push /tmp/kbd_xf.json /data/local/tmp/kbd_project.json >/dev/null
}
r17() { go "time_current" 3; }
r21() { tool tool_canvas && { has "Your own size" || swipe_up_sheet; } && go "Your own size" 3; }
r22() { tool tool_filter && { has "Save as preset" || swipe_up_sheet; } && go "Save as preset" 3; }
r23() { tool tool_adjustment && { has "Save look" || { [ "$ROT" = 1 ] && swipe 1900 650 1900 250 800 && settle 2; true; }; } && go "Save look" 3; }
r02() { tool tool_crop && { has "Custom" || { if [ "$ROT" = 1 ]; then swipe 1600 250 500 250 400; else swipe 900 1500 200 1500 400; fi; settle 1; }; } && go "Custom" 3; }
