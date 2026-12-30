# AUD-1 sound drawer walk on the emulator (owner's picks A1 B1 C1 D3 E1 F1 G1): a blank audio project with one stereo
# test sound; double-tap the sound to open its drawer, then check every pick that a screen list can prove.
# Prints VERDICT lines: tabs (A1), channel-chips (E1), pan-key (E1), picker-empty (C1), coming-faded (C1),
# card-stack (empty rule), hear-dry (G1), sync-link (F1), sync-setting (F1). Everything else is evidence.
. "$HERE_LIB/lib_app.sh"
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
verdict() { if has "$2"; then echo "VERDICT PASS $1: '$2' shown"; else echo "VERDICT FAIL $1: no '$2'"; fi; }
# a drawer tab by its description (the tab strip sits along the drawer's top), else by its text
drawer_tab() {
    local xy
    dump >/dev/null
    xy=$(python3 - /tmp/ui.xml "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter("node"):
    if n.get("content-desc") == sys.argv[2] and n.get("clickable") == "true":
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x0 + x1) // 2, (y0 + y1) // 2)
        break
PY
)
    if [ -n "$xy" ]; then adb shell input tap $xy; else tap_text "=$1" >/dev/null 2>&1 || return 1; fi
    settle 3; return 0
}
python3 - <<'PY'
import math, struct, wave
# 6 s, tone on the LEFT only (a one-sided mic), so "Left only" / "Right only" are audible on the phone check
w = wave.open('/tmp/aud1_tone.wav', 'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(48000)
fr = []
for i in range(48000 * 6):
    fr += [int(10000 * math.sin(2 * math.pi * 440 * i / 48000.0)), 0]
w.writeframes(struct.pack('<%dh' % len(fr), *fr)); w.close()
PY
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb push /tmp/aud1_tone.wav /sdcard/Download/aud1_tone.wav >/dev/null
through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1 || { shot no_blank; echo "VERDICT FAIL setup: no Blank audio project"; exit 1; }
settle 10
adb shell pm enable com.android.documentsui >/dev/null 2>&1 || true; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1 || true
tap_text "=Add" >/dev/null 2>&1; settle 3
tap_text "Music or sound" >/dev/null 2>&1; settle 3; tap_text "Browse device" >/dev/null 2>&1; settle 5
dump picker
if ! python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "aud1_tone" | grep -qv '^0$'; then
    tap_text "Show roots" >/dev/null 2>&1; settle 2
    tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3
fi
tap_text "aud1_tone" >/dev/null 2>&1 || { shot sound_not_found; echo "VERDICT FAIL setup: test sound not found"; exit 1; }
settle 6
tap_text "=When opened" >/dev/null 2>&1 || tap_text "When opened" >/dev/null 2>&1; settle 3
shot project_with_sound; listing project_with_sound 40

# open the sound's drawer: double-tap where the sound row sits (a few likely rows; the timeline draws clips itself)
opened=0
for xy in "800 2000" "540 1800" "800 1945" "540 1700" "540 1900" "540 1600"; do
    adb shell "input tap $xy & sleep 0.12; input tap $xy"; settle 4
    if has "Sound late on this phone?" || has "Hear dry" || has "Left only"; then opened=1; echo "drawer opened at $xy"; break; fi
    key 4; settle 2
done
[ "$opened" = 1 ] || { shot no_drawer; listing no_drawer 60; echo "VERDICT FAIL setup: sound drawer did not open"; exit 1; }
shot drawer_open; listing drawer_open 70

# A1: three tabs, Sound / Effects / Move
n=0; for t in Sound Effects Move; do dump >/dev/null; python3 - /tmp/ui.xml "$t" <<'PY' && n=$((n+1))
import sys, xml.etree.ElementTree as ET
r = ET.parse(sys.argv[1]).getroot()
sys.exit(0 if any(x.get("content-desc") == sys.argv[2] or x.get("text") == sys.argv[2] for x in r.iter("node")) else 1)
PY
done
[ "$n" = 3 ] && echo "VERDICT PASS tabs: Sound, Effects and Move" || echo "VERDICT FAIL tabs: $n of Sound, Effects, Move found"

# E1: the drawer opens on its Sound tab (tapping the tab on screen folds the drawer, so do not tap it)
shot sound_tab; listing sound_tab 70
verdict channel-chips "Left only"
has "Swap" && has "=Mono" && echo "NOTE Mono and Swap chips present"
tap_text "Left only" >/dev/null 2>&1; settle 2; shot left_only_on
# the pan key diamond is found by its hover label (Android shows it as the tooltip / description)
if has "Add a pan key here"; then
    echo "VERDICT PASS pan-key: the pan row has its key diamond"
    tap_text "Add a pan key here" >/dev/null 2>&1; settle 2; shot pan_key_added
else
    echo "VERDICT FAIL pan-key: no pan key diamond"
fi

# C1 + empty rule + G1: Effects tab with no effects shows the picker sections directly
drawer_tab Effects || echo "NOTE no Effects tab to tap"
shot effects_empty; listing effects_empty 80
if has "CLEAN UP" && has "=SPACE" && has "No effects yet"; then
    echo "VERDICT PASS picker-empty: an empty clip shows the picker sections"
else
    echo "VERDICT FAIL picker-empty: picker sections not shown on an empty clip"
fi
verdict coming-faded "coming"
verdict hear-dry "Hear dry"
tap_text "Telephone" >/dev/null 2>&1; settle 1; shot coming_tapped
tap_text "=Reverb" >/dev/null 2>&1 || tap_text "Reverb" >/dev/null 2>&1; settle 3
shot reverb_added; listing reverb_added 80
if has "+ Add effect" && ! has "No effects yet"; then
    echo "VERDICT PASS card-stack: after adding Reverb the tab is the card stack with + Add effect"
else
    echo "VERDICT FAIL card-stack: no card stack after adding Reverb"
fi
hold_text "Hear dry" 1500; shot hear_dry_held

# F1: Move tab link opens the sound delay setting
drawer_tab Move || echo "NOTE no Move tab to tap"
shot move_tab; listing move_tab 60
verdict sync-link "Sound late on this phone?"
tap_text "Sound late on this phone?" >/dev/null 2>&1; settle 3
shot sync_sheet; listing sync_sheet 50
if has "Offset" || has "Test" || has "ms"; then
    echo "VERDICT PASS sync-setting: the link opened the sound delay setting"
else
    echo "VERDICT FAIL sync-setting: the link opened nothing recognisable"
fi
key 4; settle 2

# W1-P020: the GROUP section at the foot of the Sound tab (scroll the drawer to reach it)
drawer_tab Sound || echo "NOTE no Sound tab to tap"
for i in 1 2 3; do has "+ New group" && break; swipe 540 1300 540 400 600; settle 2; done
shot group_section; listing group_section 70
verdict group-section "+ New group"
tap_text "+ New group" >/dev/null 2>&1; settle 2
for i in 1 2; do has "Mute group" && break; swipe 540 1300 540 400 600; settle 2; done
shot group_made; listing group_made 70
if has "Group 1" && has "Mute group" && has "Rename group"; then
    echo "VERDICT PASS group-made: a new group took this lane, with its volume, mute and tools"
else
    echo "VERDICT FAIL group-made: no new group controls"
fi
tap_text "+ Reverb" >/dev/null 2>&1; settle 2
for i in 1 2; do has "play in the export" && break; swipe 540 1300 540 400 600; settle 2; done
shot group_fx; listing group_fx 70
verdict group-fx-note "play in the export"
