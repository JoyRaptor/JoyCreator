# Two phones, one take (REM-fleet + FLD-e, 12-22): the workflow's emulator is the filming phone, a second one booted here
# is the camera. Joining, the number on both and each owner's yes or no, strangers refused, one record button, the file sent over, the angles cut
# in Studio. Emulators cannot find each other by name, so the number is typed. No sound here (-noaudio), so lining up by
# sound is not proven by this. PASS/FAIL lines in result.txt; a line whose groundwork failed says NOT REACHED instead.
# limit: 2100 seconds (two phones to boot, four times joining, one take, Studio)
# Start it with CLOUD_BUILD_WORKFLOW_REF=<pushed branch> and that branch's full commit id as the ref: anything else stops here.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
# STOP: the line that failed and that the next ones stand on. They are then not judged at all.
STOP=""
ok() { if [ -n "$STOP" ]; then say "NOT REACHED $1 (needs: $STOP)"; elif [ "$2" = 0 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
is() { if [ "$2" = "$3" ]; then ok "$1" 0; else ok "$1 (wanted $3, got $2)" 1; fi; }
must() { ok "$1" "$2"; [ "$2" = 0 ] || STOP="${STOP:-$1}"; }
P1=emulator-5554; P2=emulator-5556
on() { export ANDROID_SERIAL=$1; }
has() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }      # in what was read last
sees() { dump; has "$1"; }
see() { wait_for "$2" "${3:-15}" >/dev/null 2>&1; ok "$1" $?; }
# gone <what> <what this screen always shows>: only a screen that was really read can prove that something is missing
gone() { dump; has "$2" && ! has "$1"; }
# Never the screen before this one: when uiautomator gives up (the question's card never stands still), its old file stayed
# and was read again (12-25: 11 of 11 readings with the question up). Its own words go to dump_errors.txt.
dump() {
    local how said
    for how in "" --windows; do
        : > /tmp/ui.xml
        adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
        said=$(adb shell uiautomator dump $how /sdcard/ui.xml 2>&1 | tr -d '\r' | tail -1)
        adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
        grep -q '<node' /tmp/ui.xml && break
        echo "$(date +%T) $ANDROID_SERIAL dump $how: $said" >> "$OUT/dump_errors.txt"
        : > /tmp/ui.xml
    done
    [ -n "${1:-}" ] && cp /tmp/ui.xml "$OUT/ui_$1.xml"
    grep -q '<node' /tmp/ui.xml
}
# look <name>: one picture, and the words in it with their places, for a screen that keeps moving
look() {
    shot "$1"
    python3 "$HERE_LIB/picture_text.py" "$(ls -t "$OUT"/*_"$1".png | head -1)" /tmp/ui.xml || : > /tmp/ui.xml
    cp /tmp/ui.xml "$OUT/ui_$1.xml"
}
# press <what>: tap it where the last reading saw it
press() { local at; at=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1"); [ -n "$at" ] && adb shell input tap $at; }
python3 -c "import PIL" 2>/dev/null || pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
command -v tesseract >/dev/null || { sudo apt-get update -q; sudo apt-get install -y -q tesseract-ocr; } >/dev/null 2>&1

# ---- what runs here ----
# The walk comes from the workflow's commit and the app from the ref asked for: an old walk once judged a new app (12-25).
# Only a full commit id, built in this same run, says for certain which app this is.
runs() {
    local walk=${GITHUB_SHA:-unknown} here ref apk
    here=$(git rev-parse HEAD 2>/dev/null)
    read -r ref apk <<< "$(python3 -c 'import json, os
i = json.load(open(os.environ["GITHUB_EVENT_PATH"]))["inputs"]; print(i["ref"], i.get("apk_run") or "built-here")' 2>/dev/null)"
    say "INFO the walk is from commit $walk"
    say "INFO the app is from commit ${here:-unknown} (asked for: ${ref:-unknown}, app: ${apk:-unknown})"
    [ "$walk" = "$here" ] && [ "$ref" = "$here" ] && [ "$apk" = built-here ]
}
runs; must "the walk and the app are of one commit, the one asked for" $?
[ -z "$STOP" ] || exit 1
# Can it read our question at all? Drawn copies first, before a second phone is even started.
python3 "$HERE_LIB/picture_text.py" --self-test . "$OUT" > "$OUT/reader.txt" 2>&1; READS=$?; cat "$OUT/reader.txt"
must "the reader reads a drawn copy of both questions, number and buttons" $READS
[ -z "$STOP" ] || exit 1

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
wait_for "Waiting for the other phone" 15 >/dev/null 2>&1; must "the other phone is waiting" $?
shot join_waiting
is "a web page is refused" "$(code_of -H 'Origin: http://evil.example' "$C/fleet/about")" 400
for u in about look files piece; do is "a stranger is refused /fleet/$u" "$(code_of "$C/fleet/$u")" 401; done
is "a stranger cannot start a take" "$(code_of -X POST "$C/fleet/record?want=start")" 401
settle 3
gone "Keep this screen open" "Waiting for the other phone"; ok "and nothing is filming" $?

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
# The whole address must stand in the box: a slow keyboard swallowed the last two figures (12-25), and what was left was
# still a good address, of nobody. (A phone keypad makes the colon a semicolon; the app takes both.)
typed() { dump; python3 - <<'PY'
import re, sys, xml.etree.ElementTree as ET
try: all_ = [n.get('text', '') for n in ET.parse('/tmp/ui.xml').getroot().iter('node')]
except Exception: all_ = []
sys.exit(0 if any(re.fullmatch(r'10\.0\.2\.2[:;,*#]18096', t) for t in all_) else 1)
PY
}
# join: from the Remote card to the press on "Let it join", with the address checked. 1 = it could not be typed.
join() {
    local k part
    on $P1
    for k in 1 2 3; do sees "Add a phone" && break; adb shell input swipe 500 1700 500 700 300; settle 1; done
    # No Escape to put the keyboard away: it closes the sheet, and the number with it. The button is above the keyboard,
    # and pressing it puts the keyboard away, as for a person.
    for k in 1 2 3; do
        sees "Let it join" || { tap_text "Add a phone" >/dev/null 2>&1; settle 2; }
        tap_text "Or type the number it shows" >/dev/null 2>&1 || tap_text "10.0" >/dev/null 2>&1
        settle $((4 * k))                 # the first keyboard of a boot takes its time
        adb shell input keyevent 123 $(printf '67 %.0s' $(seq 24)); settle 1
        for part in 10.0. 2.2: 180 96; do adb shell input text "$part"; settle 1; done
        typed && { tap_lowest "Let it join"; ASKED=$(now); note "asked"; return 0; }
        shot number_missing
        echo "the number is not in the box, once more ($k)"
    done
    return 1
}
figures() { python3 - <<'PY'
import re, xml.etree.ElementTree as ET
try: all_ = [n.get('text', '') for n in ET.parse('/tmp/ui.xml').getroot().iter('node')]
except Exception: all_ = []
for t in all_:
    m = re.search(r'shows? (\d{4}|\d{2} \d{2})(?!\d)', t)          # the question's own words: never the clock's figures
    if m: print(m.group(1).replace(' ', '')); break
PY
}
SAME="Is it the same number"; LET="Both phones should show"
# times.txt: when the walk asked, saw and pressed. The app gives a minute, and these emulators are slow.
now() { date +%s.%N | cut -c1-14; }
ASKED=$(now)
note() { echo "$(date +%T) +$(python3 -c "print(round($(now) - $ASKED, 1))") s: $1" | tee -a "$OUT/times.txt"; }
# asked <phone> <question> <name>: is that question on that phone? NUM = its number, only when two pictures of it say the
# same and none says another. The pictures and their words stay, as proof.
asked() {
    NUM=""
    [ -z "$STOP" ] || return 1
    local k n was="" seen=1
    on "$1"
    for k in 1 2 3 4; do
        look "$3"; has "$2" || continue
        [ $seen = 0 ] || note "$3 seen"
        seen=0; n=$(figures); note "$3 reads '$n'"
        [ -n "$n" ] || continue
        if [ -z "$was" ]; then was=$n; continue; fi
        [ "$was" = "$n" ] && NUM=$n
        return 0
    done
    # no picture gave a number: uiautomator's words, when it has any, are the screen's own text and need no second look
    dump "$3_tree"; has "$2" && { seen=0; [ -n "$was" ] || NUM=$(figures); note "$3 tree reads '$(figures)'"; }
    return $seen
}
# opened <round>: when each phone's own log says a new window of the app came up after the press
opened() { local P; for P in $P1 $P2; do on $P
    adb logcat -d -v epoch -s CoreBackPreview 2>/dev/null > /tmp/windows.txt
    say "INFO round $1: $(python3 - "$ASKED" "$PKG" "$P" <<'PY'
import re, sys
asked, seen, new = float(sys.argv[1]), set(), []
for l in open('/tmp/windows.txt', errors='replace'):
    m = re.match(r'\s*(\d+\.\d+).*Window\{(\w+) u0 ' + re.escape(sys.argv[2]) + r'/', l)
    if not m: continue
    if m.group(2) not in seen and float(m.group(1)) >= asked - 3: new.append('+%.1f s' % (float(m.group(1)) - asked))
    seen.add(m.group(2))
print(sys.argv[3], 'opened a window at', ', '.join(new) or 'no time its log knows')
PY
)"; done; }
# meet <round>: ask, and see the question and the number on BOTH phones. Nothing after it counts without that. The app
# gives a minute from the press on, so nothing here takes longer than it must.
meet() {
    STOP=""; N1=""; N2=""
    join; must "round $1: the whole address is typed and sent" $?
    asked $P1 "$SAME" "r$1_question_base"; must "round $1: the filming phone asks its owner" $?
    N1=$NUM
    asked $P2 "$LET" "r$1_question_camera"; must "round $1: the camera asks its owner" $?
    N2=$NUM
    [ -n "$N1" ] || STOP="${STOP:-the number on the filming phone, alike in two pictures}"
    [ -n "$N2" ] || STOP="${STOP:-the number on the camera, alike in two pictures}"
    [ -n "$N1" ] && [ "$N1" = "$N2" ]; must "round $1: both phones show the same number ($N1, $N2)" $?
}
# here/there <Yes|No...>: that phone's owner answers the question that is on its screen now
answer() {
    local k=1
    if [ -z "$STOP" ]; then
        on "$1"
        for k in 1 2 3; do look "$4"; has "$2" && break; done
        has "$2" || dump "$4_tree"
        has "$2" && press "$3"; k=$?
        [ $k = 0 ] && note "$5" || note "NOT pressed, the question was not up: $5"
    fi
    must "$5" $k; settle 2
}
here() { answer $P1 "$SAME" "=$1" "$2_press_base" "round ${2#r}: $1 is pressed on the filming phone"; }
there() { answer $P2 "$LET" "$1" "$2_press_camera" "round ${2#r}: ${1#=} is pressed on the camera"; }
# nobody <words>: neither phone kept the other. The filming phone has no tiles, the camera still waits.
nobody() {
    opened "${2:1:1}"
    on $P1; key 4; settle 9; remote_tab; settle 2       # the camera rests a little after a No
    gone "=This phone" "Add a phone"; ok "$1: the filming phone has nobody" $?; shot "$2_base"
    on $P2; gone "can film with this phone" "Waiting for the other phone"; ok "$1: the camera has nobody" $?; shot "$2_camera"
}

# 1. Yes here, No there.
meet 1
here Yes r1
on $P1; wait_for "Say yes on" 2 >/dev/null 2>&1; has "$N1"; ok "after its yes it waits for the other phone, the number in sight" $?; shot yes_here_waiting
there "=No" r1
nobody "a No there lets nobody in" r1_after

# 2. Yes there first, then No here.
meet 2
there "Let it in" r2
on $P2; wait_for "Waiting for the other phone" 6 >/dev/null 2>&1; ok "the camera waits for the filming phone's yes" $?; shot yes_there_waiting
here No r2                                  # presses only when the question is still up: a yes there alone joins nothing
nobody "a No here lets nobody in" r2_after

# 3. No here while the camera is still asking: its question goes away, well before its minute is over.
meet 3
here No r3
on $P2; wait_for "Waiting for the other phone" 3 >/dev/null 2>&1; gone "$LET" "Waiting for the other phone"; WENT=$?
note "the camera's question looked for again"; SLOW="an answer before the minute ends by itself"
python3 -c "import sys; sys.exit($(now) - $ASKED > 55)" || STOP="${STOP:-$SLOW}"
ok "after a No here the camera stops asking" $WENT
[ "$STOP" != "$SLOW" ] || STOP=""
nobody "a No before the camera answered" r3_after

# 4. Yes on both.
meet 4
here Yes r4
there "Let it in" r4
wait_for "can film with this phone" 20 >/dev/null 2>&1; must "the camera says who may film with it" $?
opened 4
if [ -n "$STOP" ]; then      # why: Android's own words on both phones, and where it was stuck
    for P in $P1 $P2; do on $P; shot not_joined; adb logcat -d > "$OUT/logcat_not_joined_$P.txt" 2>/dev/null; done
    adb shell dumpsys activity exit-info "$PKG" > "$OUT/exit_info_camera.txt" 2>/dev/null
    adb root >/dev/null 2>&1; settle 3
    adb shell 'cat /data/anr/anr_* 2>/dev/null' | head -c 3000000 > "$OUT/anr_camera.txt"
    ok "the take on both phones, the film sent over, the angles in Studio, and leaving" 1
    on $P1; key 4; settle 1; adb shell am force-stop "$PKG"; adb -s $P2 emu kill >/dev/null 2>&1; exit 1
fi
shot join_ready
on $P1; wait_for "Film on the ticked phones" 60 >/dev/null 2>&1
see "this phone's own tile is there" "This phone"
wait_for "Film on the ticked phones" 15 >/dev/null 2>&1; must "one button films on every ticked phone" $?
shot two_phones

# ---- one take on both ----
tap_text "Film on the ticked phones" >/dev/null 2>&1; settle 16
wait_for "Stop on every phone" 15 >/dev/null 2>&1; must "the button now stops" $?
shot filming_base
on $P2; see "the camera phone films too" "Keep this screen open"; shot filming_camera
is "a stranger still cannot stop it" "$(code_of -X POST "$C/fleet/record?want=stop")" 401
on $P1; settle 4
tap_text "Stop on every phone" >/dev/null 2>&1
wait_for "Cut the angles in Studio" 45 >/dev/null 2>&1; CAME=$?; must "the other phone's film came over" $CAME
if [ $CAME != 0 ]; then on $P2; shot camera_after_stop; adb logcat -d > "$OUT/logcat_camera_after_stop.txt" 2>/dev/null; on $P1; fi
shot take_home
on $P1; FILES=$(adb shell "find /sdcard/Android/data/$PKG /sdcard/Download /sdcard/DCIM /data/data/$PKG/files -name '*.mp4' -size +10k" 2>/dev/null | tr -d '\r'); echo "$FILES"
[ "$(echo "$FILES" | grep -c mp4)" -ge 2 ]; ok "two recordings are on the filming phone" $?

# ---- Studio ----
tap_text "Cut the angles in Studio" >/dev/null 2>&1
wait_for "Cut to " 120 >/dev/null 2>&1; must "Studio opens with every angle on top" $?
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
[ -n "$OTHER" ] && [ "$(grep -o "content-desc=\"$OTHER\"" "$OUT/ui_studio.xml" | wc -l)" = 1 ]; must "each angle has its own name ($OTHER)" $?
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
C2=$(count); if [ $CUT = 0 ]; then is "one undo takes the cut back" "${C2##* }" "${C0##* }"; else say "NOT REACHED one undo takes the cut back (needs: a cut)"; fi
shot after_undo; picture "undo keeps a picture" after_undo
say "INFO decoder hand-over failures on this emulator: $(adb logcat -d 2>/dev/null | grep -c "consecutive failures")"

# ---- leaving the join screen ends everything (it needs the joining, not Studio) ----
STOP=""
on $P2; key 4; settle 4
is "after leaving, the camera phone is out of reach" "$(code_of "$C/fleet/about")" 000
on $P1; remote_tab; settle 6; see "its tile says so" "Not here"; shot camera_gone
for P in $P1 $P2; do on $P; adb logcat -d > "$OUT/logcat_$P.txt" 2>/dev/null
    grep -A2 "FATAL EXCEPTION" "$OUT/logcat_$P.txt" | grep -q "$PKG" && say "FAIL a crash on $P" || say "PASS no crash on $P"; done
on $P1
! grep -qE "^(FAIL|NOT REACHED)" "$OUT/result.txt"
