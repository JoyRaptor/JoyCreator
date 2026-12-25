# Two phones, one take (REM-fleet + FLD-e, 12-22): the workflow's emulator is the filming phone, a second one booted here
# is the camera. Joining, the number on both and each owner's yes or no, strangers refused, one record button, the file sent over, the angles cut
# in Studio. Emulators cannot find each other by name, so the number is typed. No sound here (-noaudio), so lining up by
# sound is not proven by this. PASS/FAIL lines in result.txt.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
ok() { if [ "$2" = 0 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
is() { if [ "$2" = "$3" ]; then say "PASS $1"; else say "FAIL $1 (wanted $3, got $2)"; fi; }
P1=emulator-5554; P2=emulator-5556
on() { export ANDROID_SERIAL=$1; }
sees() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
see() { wait_for "$2" "${3:-15}" >/dev/null 2>&1; ok "$1" $?; }

# ---- the second phone ----
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
IMG=$(ls -d "$SDK"/system-images/android-*/google_apis/x86_64 | head -1 | sed "s|$SDK/||; s|/|;|g")
AVDM=$(ls "$SDK"/cmdline-tools/*/bin/avdmanager | head -1)
echo no | "$AVDM" create avd -f -n second -k "$IMG" -d pixel_3 >/dev/null 2>&1
printf 'hw.ramSize=3072\nvm.heapSize=512\nhw.keyboard=yes\n' >> "$HOME/.android/avd/second.avd/config.ini"
"$SDK/emulator/emulator" -avd second -port 5556 -no-window -gpu swangle_indirect -no-snapshot -noaudio -no-boot-anim \
    -memory 3072 -camera-back emulated -camera-front emulated > "$OUT/second_emulator.log" 2>&1 &
EMU2=$!
trap 'kill $EMU2 2>/dev/null' EXIT
on $P2
for i in $(seq 1 150); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] || { say "FAIL the second emulator did not boot"; exit 1; }
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
adb shell wm size 1080x2220; adb shell wm density 315
for p in com.android.documentsui com.google.android.documentsui; do adb shell pm disable-user --user 0 $p >/dev/null 2>&1; done
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
ADB_TIMEOUT=240 adb install -r -g apk/app-debug.apk | tail -1

remote_tab() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 2 >/dev/null 2>&1; settle 8; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done; }
for P in $P1 $P2; do
    on $P
    for p in POST_NOTIFICATIONS CAMERA RECORD_AUDIO WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do
        adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
    done
    through_intro
    remote_tab
done

# ---- nobody can reach a phone that did not join ----
adb -s $P2 forward tcp:18096 tcp:8096 >/dev/null
code_of() { curl -s -m 15 -o "$OUT/last.txt" -w '%{http_code}' "$@"; }
C=http://127.0.0.1:18096
is "before Join as a camera nothing answers" "$(code_of "$C/fleet/about")" 000

on $P1
shot remote_alone
tap_text "Add a phone" >/dev/null 2>&1; settle 2
see "Add a phone opens the list of phones nearby" "Phones nearby"
shot add_sheet
key 4; settle 1

on $P2
for k in 1 2 3; do sees "Join as a camera" && break; adb shell input swipe 500 1700 500 700 300; settle 1; done
tap_text "=Join as a camera" >/dev/null 2>&1; settle 6
see "the other phone is waiting" "Waiting for the other phone"
shot join_waiting
is "a web page is refused" "$(code_of -H 'Origin: http://evil.example' "$C/fleet/about")" 400
for u in about look files piece; do is "a stranger is refused /fleet/$u" "$(code_of "$C/fleet/$u")" 401; done
is "a stranger cannot start a take" "$(code_of -X POST "$C/fleet/record?want=start")" 401
settle 3
sees "Keep this screen open"; [ $? != 0 ]; ok "and nothing is filming" $?

# ---- joining ----
on $P1
# A phone found nearby has a button of its own above; the one beside the typed number is the lowest.
tap_lowest() { dump; set -- $(python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
best = None
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    if sys.argv[1] in (n.get('text', ''), n.get('content-desc', '')):
        a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds')))
        if best is None or b > best[1]: best = ((a + c) // 2, (b + d) // 2)
print(*(best or ()))
PY
); [ -n "$2" ] && adb shell input tap "$1" "$2"; }
join() {
    for k in 1 2 3; do sees "Add a phone" && break; adb shell input swipe 500 1700 500 700 300; settle 1; done
    # No Escape to put the keyboard away: it closes the sheet, and the number with it. The button is above the keyboard,
    # and pressing it puts the keyboard away, as for a person.
    for k in 1 2 3; do
        sees "Let it join" || { tap_text "Add a phone" >/dev/null 2>&1; settle 2; }
        tap_text "Or type the number it shows" >/dev/null 2>&1; settle 3
        adb shell input text 10.0.2.2:18096; settle 1
        sees "10.0.2.2" && break
        shot number_missing
        echo "the number is not in the box, once more ($k)"
    done
    tap_lowest "Let it join"; settle 4
}
figures() { dump "$1"; python3 - <<'PY'
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    m = re.search(r'(?<!\d)(\d{4}|\d{2} \d{2})(?!\d)', n.get('text', ''))
    if m and '10.0' not in n.get('text', ''):
        print(m.group(1).replace(' ', '')); break
PY
}
SAME="Is it the same number on both phones?"
# This phone's owner answers too (12-25). An older version does not ask here: then there is nothing to tap.
here() { on $P1; sees "$SAME" && tap_text "=$1" >/dev/null 2>&1; settle 2; }

# 1. Yes here, No there.
join
N1=$(figures number_base); shot number_on_base
see "the filming phone asks its owner too" "$SAME"
on $P2; wait_for "Let it in" 60 >/dev/null 2>&1
N2=$(figures number_camera); shot number_on_camera
[ -n "$N1" ] && [ "$N1" = "$N2" ]; ok "both phones show the same number ($N1, $N2)" $?
here Yes; shot yes_here_waiting
see "after its yes it waits for the other phone, the number in sight" "$N1"
on $P2; tap_text "=No" >/dev/null 2>&1; settle 3
on $P1; shot no_there
key 4; settle 9; remote_tab           # it rests a little after a No
sees "=This phone"; [ $? != 0 ]; ok "a No there lets nobody in" $?
settle 6

# 2. Yes there first, then No here.
join
on $P2; wait_for "Let it in" 60 >/dev/null 2>&1; tap_text "Let it in" >/dev/null 2>&1; settle 5
shot yes_there_waiting
see "the camera waits for the filming phone's yes" "Waiting for the other phone"
on $P1; shot still_asked_here
see "the other phone's yes alone joins nothing: this one is still asked" "$SAME"
here No; shot no_here
key 4; settle 2; remote_tab
sees "=This phone"; [ $? != 0 ]; ok "a No here lets nobody in" $?
on $P2; settle 2; see "and the camera keeps nobody" "Waiting for the other phone"

# 3. No here while the camera is still asking: its question goes away.
on $P1; join
on $P2; wait_for "Let it in" 60 >/dev/null 2>&1
here No; settle 3
on $P2; sees "Let it in"; [ $? != 0 ]; ok "after a No here the camera stops asking" $?
shot question_gone

# 4. Yes on both.
on $P1; key 4; settle 1; remote_tab; join
here Yes
on $P2; wait_for "Let it in" 60 >/dev/null 2>&1; tap_text "Let it in" >/dev/null 2>&1; settle 4
see "the camera says who may film with it" "can film with this phone"
if ! sees "can film with this phone"; then      # why it went away: Android's own words, and where it was stuck
    shot camera_not_joined; adb logcat -d > "$OUT/logcat_camera_not_joined.txt" 2>/dev/null
    adb shell dumpsys activity exit-info "$PKG" > "$OUT/exit_info_camera.txt" 2>/dev/null
    adb root >/dev/null 2>&1; settle 3
    adb shell 'cat /data/anr/anr_* 2>/dev/null' | head -c 3000000 > "$OUT/anr_camera.txt"
    on $P1; key 4; settle 1; adb shell am force-stop "$PKG"; adb -s $P2 emu kill >/dev/null 2>&1; exit 1
fi
shot join_ready
on $P1; wait_for "Film on the ticked phones" 60 >/dev/null 2>&1
see "this phone's own tile is there" "This phone"
see "one button films on every ticked phone" "Film on the ticked phones"
shot two_phones

# ---- one take on both ----
tap_text "Film on the ticked phones" >/dev/null 2>&1; settle 16
see "the button now stops" "Stop on every phone"
shot filming_base
on $P2; see "the camera phone films too" "Keep this screen open"; shot filming_camera
is "a stranger still cannot stop it" "$(code_of -X POST "$C/fleet/record?want=stop")" 401
on $P1; settle 4
tap_text "Stop on every phone" >/dev/null 2>&1
wait_for "Cut the angles in Studio" 45 >/dev/null 2>&1; CAME=$?; (exit $CAME); ok "the other phone's film came over" $CAME
if [ $CAME != 0 ]; then on $P2; shot camera_after_stop; adb logcat -d > "$OUT/logcat_camera_after_stop.txt" 2>/dev/null; on $P1; fi
shot take_home
on $P1; FILES=$(adb shell "find /sdcard/Android/data/$PKG /sdcard/Download /sdcard/DCIM /data/data/$PKG/files -name '*.mp4' -size +10k" 2>/dev/null | tr -d '\r'); echo "$FILES"
[ "$(echo "$FILES" | grep -c mp4)" -ge 2 ]; ok "two recordings are on the filming phone" $?

# ---- Studio ----
tap_text "Cut the angles in Studio" >/dev/null 2>&1
wait_for "Cut to " 120 >/dev/null 2>&1; ok "Studio opens with every angle on top" $?
settle 8; shot studio_angles; dump studio
OTHER=$(python3 - <<'PY'
import xml.etree.ElementTree as ET
seen = []
for n in ET.parse('/tmp/ui.xml').getroot().iter('node'):
    d = n.get('content-desc', '')
    if d.startswith('Cut to '): seen.append(d)
print(seen[1] if len(seen) > 1 else '')
PY
)
echo "other angle: $OTHER"
[ -n "$OTHER" ] && [ "$(grep -o "content-desc=\"$OTHER\"" "$OUT/ui_studio.xml" | wc -l)" = 1 ]; ok "each angle has its own name ($OTHER)" $?
project() { adb shell "cat \$(ls -td /data/data/$PKG/files/faditor/projects/*/ | head -1)project.json" > "$1" 2>/dev/null; }
count() { settle 2; project /tmp/p.json; python3 - <<'PY'
import json
def clips(o):
    if isinstance(o, dict):
        if 'takeId' in o: yield o
        for v in o.values(): yield from clips(v)
    elif isinstance(o, list):
        for v in o: yield from clips(v)
try:
    all_ = list(clips(json.load(open('/tmp/p.json'))))
    print(sum(1 for c in all_ if c.get('layerId')), sum(1 for c in all_ if not c.get('layerId')))
except Exception as e:
    print('unreadable', e)
PY
}
# Is there a picture in Studio's big preview? The emulated camera's room is bright; an empty preview is black.
pip install --quiet pillow >/dev/null 2>&1
picture() { python3 - "$(ls -t "$OUT"/*_"$2".png | head -1)" <<'PY'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert('L'); w, h = im.size
px = list(im.crop((int(w * .28), int(h * .2), int(w * .7), int(h * .6))).resize((40, 40)).getdata())
print(f"preview brightness {sum(px) / len(px):.0f}")
sys.exit(0 if sum(px) / len(px) > 40 else 1)
PY
ok "$1" $?; }
picture "Studio shows the film at the start" studio_angles
C0=$(count); cp /tmp/p.json "$OUT/project_start.json"; echo "angles and film pieces: $C0"
is "two angles are on the timeline" "${C0%% *}" 2
# play a little, tap the other angle while it plays, let it run, pause
tap_text "Play or pause" >/dev/null 2>&1; settle 3; shot playing; picture "it plays with a picture" playing
tap_text "=$OTHER" >/dev/null 2>&1; settle 2
shot cut_while_playing; picture "the tapped angle shows at once" cut_while_playing
tap_text "Play or pause" >/dev/null 2>&1; settle 5
shot cut_paused; picture "the cut keeps its picture once paused" cut_paused
C1=$(count); cp /tmp/p.json "$OUT/project_cut.json"; echo "after a cut while playing: $C1"
[ "${C1##* }" -gt "${C0##* }" ] 2>/dev/null; CUT=$?; (exit $CUT); ok "a tap while it plays cuts the film (${C0##* } pieces, then ${C1##* })" $?
is "the angles are untouched" "${C1%% *}" 2
tap_text "=Undo" >/dev/null 2>&1; settle 5
C2=$(count); if [ $CUT = 0 ]; then is "one undo takes the cut back" "${C2##* }" "${C0##* }"; else say "FAIL undo not tried: there was no cut"; fi
shot after_undo; picture "undo keeps a picture" after_undo
say "INFO decoder hand-over failures on this emulator: $(adb logcat -d 2>/dev/null | grep -c "consecutive failures")"

# ---- leaving the join screen ends everything ----
on $P2; key 4; settle 4
is "after leaving, the camera phone is out of reach" "$(code_of "$C/fleet/about")" 000
on $P1; remote_tab; settle 6; see "its tile says so" "Not here"; shot camera_gone
for P in $P1 $P2; do on $P; adb logcat -d > "$OUT/logcat_$P.txt" 2>/dev/null
    grep -A2 "FATAL EXCEPTION" "$OUT/logcat_$P.txt" | grep -q "$PKG" && say "FAIL a crash on $P" || say "PASS no crash on $P"; done
on $P1
