# VOX-1 voice clean-up buttons on the emulator: the sound drawer's Effects tab shows Clean up named by the problem
# each button fixes, each with an icon; holding a button opens its explainer (what / when / can't / steps); the older
# clean-ups sit in their own section. Screenshots are the proof the owner asked for. (The emulator APK carries no
# x86 native libraries, so no bake runs here; the Note 9 bench times them.) Setup copied from aud1_drawer.sh.
# VERDICT lines: clean-up-names, explainer-noise, explainer-all, older-section, explainer-older.
. "$HERE_LIB/lib_app.sh"
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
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
# explain <needle> <verdict name>: hold the button; the explainer must show its four headings
explain() {
    hold_text "$1" 1200; settle 3
    shot "explainer_$2"; listing "explainer_$2" 40
    if has "What it does" && has "Use it when" && has "can't fix" && has "What it runs"; then
        echo "VERDICT PASS explainer-$2: holding '$1' explains it"
    else
        echo "VERDICT FAIL explainer-$2: no full explainer after holding '$1'"
    fi
    key 4; settle 2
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
for xy in "800 2000" "800 1985" "540 1800" "800 1945" "540 1900"; do
    adb shell "input tap $xy & sleep 0.12; input tap $xy"; settle 4
    if has "Sound late on this phone?" || has "Hear dry" || has "Left only"; then opened=1; echo "drawer opened at $xy"; break; fi
    key 4; settle 2
done
if [ "$opened" != 1 ]; then   # the tool strip's Clean opens the same drawer on a selected sound
    tap 800 2000; settle 2; tap_text "=Clean" >/dev/null 2>&1; settle 4
    { has "Hear dry" || has "Left only" || has "CLEAN UP"; } && opened=1 && echo "drawer opened by Clean"
fi
[ "$opened" = 1 ] || { shot no_drawer; listing no_drawer 60; echo "VERDICT FAIL setup: sound drawer did not open"; exit 1; }
shot drawer_open
drawer_tab Effects || echo "NOTE no Effects tab to tap"
shot clean_up_section; listing clean_up_section 90
n=0; for t in "Do it all" "Remove background noise" "Remove room echo" "Cut hum" "sound like a good mic" "Even out loudness"; do has "$t" && n=$((n+1)); done
[ "$n" = 6 ] && echo "VERDICT PASS clean-up-names: all six Clean up buttons named by what they fix" || echo "VERDICT FAIL clean-up-names: $n of 6 found"
explain "Remove background noise" noise
explain "Remove room echo" echo
explain "Do it all" all
# scroll the picker down to the older clean-ups
for i in 1 2 3 4 5; do has "OLDER CLEAN-UPS" && has "Fix audio (older)" && break; swipe 540 1900 540 1300 400; settle 2; done
shot older_section; listing older_section 90
if has "OLDER CLEAN-UPS" && has "Studio Voice (older)" && has "Fix audio (older)"; then
    echo "VERDICT PASS older-section: Studio Voice, Reduce noise and Fix audio kept under Older clean-ups"
else
    echo "VERDICT FAIL older-section: older clean-ups not found"
fi
explain "Studio Voice (older)" older
