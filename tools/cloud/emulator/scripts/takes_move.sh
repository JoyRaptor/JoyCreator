# FR2-d: recordings move from inside the app to the Joy Creator folder, are killed half-way, updated over, and put back.
# Made-up TEST films in files/FadCam and files/Joy Creator, forty projects (with their .bak) and a player edit that use them.
# After every step each film's bytes must exist and each project must name a file that has the right ones.
# VERDICT lines: held, plan, killed copying, killed linking, moved, dates, edit, library, day, trash, room, back, films page, screens, crash.
. "$HERE_LIB/lib_owed.sh"
start_clean
say() { echo "$*" | tee -a "$OUT/result.txt"; }
FILES="/sdcard/Android/data/$PKG/files"
REAL="/storage/emulated/0/Android/data/$PKG/files"
D=/sdcard/Documents/JoyCreatorTest
PROJ=/data/data/$PKG/files/faditor/projects
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
W=$(mktemp -d)
film() { ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=640x360:rate=24,hue=h=$2" -t 4 -c:v libx264 -preset ultrafast -pix_fmt yuv420p "$W/$1.mp4"; }

# put <file> <inside path>: a film from the first of December
put() {
    adb push "$1" /data/local/tmp/f.bin >/dev/null
    adb shell "mkdir -p \"$(dirname "$2")\" && cp /data/local/tmp/f.bin \"$2\" && touch -d 2026-12-01T10:00:00 \"$2\""
}
# takes <what> <words the door logs when it is done> …: runs the door and prints its lines
takes() {
    local what=$1; shift
    # Android clears its log a moment late: without this wait the last call's "done" is read as this one's (run 51423014641)
    local i; for i in $(seq 1 30); do adb logcat -c; sleep 1; adb logcat -d -s RoomDoor | grep -q "takes: " || break; done
    adb shell am start -n "$DOOR" -e room takes --es do "$what" "$@" >/dev/null
    for i in $(seq 1 90); do adb logcat -d -s RoomDoor | grep -q "takes: done" && break; sleep 1; done
    adb logcat -d -s RoomDoor | grep -o "takes: .*" | tr -d '\r'
}
# films_page <when> <button>: "Films and space" itself offers the move, or the way back (the row is low on the page)
films_page() {
    local i
    adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/cc.joycreator.space.FilmsSpaceActivity" >/dev/null; settle 12
    for i in 1 2 3 4 5; do tap_text "Bring films into your folder" >/dev/null 2>&1 && break; adb shell input swipe 540 1500 540 900 400; settle 2; done
    settle 2; adb shell input swipe 540 1500 540 1100 500; settle 2; shot "films_$1"; listing "films_$1" 60 > "$OUT/films_$1.txt"
    grep -q "$2" "$OUT/films_$1.txt" && say "VERDICT PASS films page, $1: $2" || say "VERDICT FAIL films page, $1: no '$2'"
}
sums() { adb shell "find $FILES/FadCam $FILES/Joy\ Creator $FILES/Trash $D/ -type f -not -name '*.json' -exec sha256sum {} +" 2>/dev/null | tr -d '\r'; }
# whole <when>: every film's bytes are on the phone outside the Trash, and every project names one that is there
whole() {
    sums > "$OUT/sums_$1.txt"
    adb shell "cat $PROJ/WALK-*/project.json $PROJ/WALK-*/project.json.bak" > "$W/all.json" 2>/dev/null
    python3 - "$OUT/sums_$1.txt" "$W/all.json" "$W/want.txt" "$FILES" "$W/link.txt" <<'PY'
import re, sys, urllib.parse
have = {}
for l in open(sys.argv[1], encoding="utf-8"):
    h, p = l.rstrip("\n").split(None, 1)
    have[p.replace("/storage/emulated/0/", "/sdcard/").replace("//", "/")] = h
want = [l.split() [0] for l in open(sys.argv[3])]
live = {h for p, h in have.items() if "/files/Trash/" not in p and "/.joycreator/" not in p}
bad = [h[:8] for h in want if h not in live]
inside = outside = lost = 0
for u in re.findall(r'"sourceUri"\s*:\s*"([^"]*)"', open(sys.argv[2], encoding="utf-8").read()):
    u = u.replace("\\u003d", "=").replace("\\/", "/")
    if u.startswith("content:"):
        root, rest = urllib.parse.unquote(u.split("/document/")[1]).split(":", 1)
        p = "/sdcard/" + ("Documents/" if root == "home" else "") + rest; outside += 1      # Android calls Documents "home"
        open(sys.argv[5], "w").write(u)
    else:
        p = urllib.parse.unquote(u.split("file://")[-1]).replace("/storage/emulated/0/", "/sdcard/"); inside += 1
    if have.get(p) != want[0]:
        lost += 1
        if lost < 4: print("INFO a project names", p, have.get(p, "nothing there")[:12])
print("films missing: %d, projects naming inside: %d, the folder: %d, nothing right: %d" % (len(bad), inside, outside, lost))
sys.exit(1 if bad or lost else 0)
PY
}
# check <when>: whole, and Android itself opens a project's link into the folder and gives the film's bytes
check() {
    local got ok sum; : > "$W/link.txt"
    got=$(whole "$1"); ok=$?; echo "$got" | sed "s/^/INFO $1: /"
    if [ -s "$W/link.txt" ]; then
        echo "INFO $1: link $(cat "$W/link.txt")"
        adb exec-out content read --uri "$(cat "$W/link.txt")" > "$W/through.bin" 2>/dev/null
        sum=$(sha256sum < "$W/through.bin" | cut -d' ' -f1)
        if [ "$sum" = "$(head -1 "$W/want.txt" | cut -d' ' -f1)" ]; then echo "INFO $1: Android opens the link, right bytes"
        else echo "INFO $1: Android does NOT give the film: $(head -c 200 "$W/through.bin" | tr -d '\0')"; ok=1; fi
    fi
    [ $ok -eq 0 ]
}

adb shell mkdir -p $D
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 3
choose_folder || { say "VERDICT FAIL setup: no folder chosen"; exit 0; }
film a 0; film b 90; film c 180
head -c 600000000 /dev/urandom > "$W/big.mp4"
put "$W/a.mp4" "$FILES/FadCam/Camera/Back/TEST fr2d FadCam_1.mp4"
put "$W/b.mp4" "$FILES/Joy Creator/Camera/Back/TEST fr2d FadCam_1.mp4"
put "$W/c.mp4" "$FILES/FadCam/Screen/TEST fr2d screen.mp4"
put "$W/big.mp4" "$FILES/FadCam/Camera/Back/TEST fr2d big.mp4"
put "$W/c.mp4" "$FILES/FadCam/Camera/Back/a real one.mp4"
put "$W/c.mp4" "$FILES/FadCam/Camera/Back/TEST of another lane.mp4"      # 12-23: the Note 9 had 23 such; none may move
adb shell "find $FILES/ -name '*.mp4' | xargs -d '\n' ls -l" 2>/dev/null
( cd "$W" && sha256sum a.mp4 b.mp4 c.mp4 big.mp4 ) > "$W/want.txt"

URI="file://$REAL/FadCam/Camera/Back/TEST%20fr2d%20FadCam_1.mp4"
for i in $(seq 1 40); do
    seed_project "WALK-p$i" "Walk p$i" '{"clips":[{"id":"TEST-c1","sourceUri":"'"$URI"'","inPointMs":0,"outPointMs":3000,"sourceDurationMs":4000}],"rippleMode":"ripple"}'
    adb shell "run-as $PKG cp files/faditor/projects/WALK-p$i/project.json files/faditor/projects/WALK-p$i/project.json.bak"
done
cat > "$W/Edits.json" <<JSON
{"version": 1, "edits": {"uri:$URI": {"on": 1, "changed": 1796689329454, "steps": [{"tool":"trim","at":0,"values":{"from":1,"to":3}}]}}}
JSON
adb shell mkdir -p $D/.joycreator; adb push "$W/Edits.json" $D/.joycreator/Edits.json >/dev/null
adb shell am force-stop "$PKG"; settle 2
check start || say "VERDICT FAIL setup: not whole before anything ran"

got=$(takes plan); echo "$got"
[ "$(echo "$got" | grep -c '^takes: held')" = 2 ] && [ "$(echo "$got" | grep -c 'would move')" = 4 ] \
    && say "VERDICT PASS held: only TEST films would move" || say "VERDICT FAIL held"
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 10; shot space_before; listing space_before 40
films_page before "Move 4 to your folder"

# A recorder that died left "recording in progress" on for good (Note 9, 12-23): that alone must not stop the move
adb shell am force-stop "$PKG"
adb shell "run-as $PKG sed -i -e '/recording_in_progress/d' -e 's#</map>#<boolean name=\"pref_is_screen_recording_in_progress\" value=\"true\" /><boolean name=\"is_recording_in_progress\" value=\"true\" /></map>#' shared_prefs/app_prefs.xml"
echo "INFO left on: $(adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" | grep -o 'name="[a-z_]*recording_in_progress" value="[a-z]*"' | tr '\n' ' ')"
# The waiting runs on the phone itself: adb's own round trip is longer than the moment to catch.
# killed while the forty projects are told
adb shell am force-stop "$PKG"
adb shell am start -n "$DOOR" -e room takes --es do move >/dev/null
n=$(ADB_TIMEOUT=100 adb shell "for i in \$(seq 1 2000); do n=\$(grep -l content: $PROJ/WALK-*/project.json 2>/dev/null | wc -l); if [ \$n -gt 3 ]; then am force-stop $PKG; grep -l content: $PROJ/WALK-*/project.json | wc -l; break; fi; done" | tr -d '\r')
adb shell "run-as $PKG cat files/recordings_move/log.txt" | tee "$OUT/log_killed_linking.txt"
check killed_linking && ok=1 || ok=0
[ "${n:-40}" -ge 40 ] && say "VOID killed linking: not caught half-way (${n:-never})" || { [ $ok = 1 ] && say "VERDICT PASS killed linking ($n of 40 projects told): all whole" || say "VERDICT FAIL killed linking"; }

# an update put on top, and on; killed while the big film is being copied
adb install -r -g apk/app-debug.apk | tail -1
adb shell am start -n "$DOOR" -e room takes --es do move >/dev/null
ADB_TIMEOUT=100 adb shell "for i in \$(seq 1 20000); do s=\$(stat -c %s $D/.joycreator/Writing/move-* 2>/dev/null | head -1); if [ \"\${s:-0}\" -gt 5000000 ]; then am force-stop $PKG; break; fi; done"
n=$(adb shell "stat -c %s $D/.joycreator/Writing/move-*" 2>/dev/null | head -1 | tr -d '\r')
adb shell "run-as $PKG cat files/recordings_move/log.txt" | tee "$OUT/log_killed_copying.txt"
check killed_copying && ok=1 || ok=0
case "$n" in ''|*[!0-9]*) n=0 ;; esac
[ "$n" -gt 0 ] && [ "$n" -lt 600000000 ] || { say "VOID killed copying: not caught half-way ($n)"; ok=2; }
[ $ok = 1 ] && say "VERDICT PASS killed copying (at $n of 600000000 bytes): all films and projects whole"; [ $ok = 0 ] && say "VERDICT FAIL killed copying"

got=$(takes move); echo "$got"; adb shell "ls -lR $D/" | head -40
adb shell "run-as $PKG cat files/recordings_move/log.txt" | tee "$OUT/log_moved.txt"
names=$(adb shell "ls $D/" | tr -d '\r' | grep 'TEST fr2d.*mp4' | sort | tr '\n' '|')
check moved && [ "$names" = "TEST fr2d FadCam_1 2.mp4|TEST fr2d FadCam_1.mp4|TEST fr2d big.mp4|TEST fr2d screen.mp4|" ] \
    && say "VERDICT PASS moved: after two deaths and an update each film is in the folder once" || say "VERDICT FAIL moved: $names"
grep -q "file:" "$W/all.json" && say "VERDICT FAIL links: a project or its .bak still names the inside of the app" || say "VERDICT PASS links: all forty projects and their .bak name the folder"
adb shell "stat -c '%y %n' $D/TEST*.mp4" | tee "$OUT/dates.txt"
[ "$(grep -c '^2026-12-01' "$OUT/dates.txt")" = 4 ] && say "VERDICT PASS dates kept" || say "VERDICT FAIL dates: $(cut -c1-10 "$OUT/dates.txt" | tr '\n' ' ')"
adb shell "cat $D/.joycreator/Edits.json" > "$OUT/edits.txt"
grep -q '"TEST fr2d FadCam_1.*mp4": {"on": 1' "$OUT/edits.txt" && say "VERDICT PASS edit: the player's edit followed" || say "VERDICT FAIL edit: $(head -c 300 "$OUT/edits.txt")"

open_studio WALK-p1; shot studio
adb shell am force-stop "$PKG"; adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q "TEST" >/dev/null; settle 14; shot library
got=$(adb logcat -d -s LibraryDoor:I | grep -o "shown [0-9]*:.*" | tail -1); echo "INFO library: $got"
case "$got" in "shown 5:"*) say "VERDICT PASS library: each film shows once" ;; *) say "VERDICT FAIL library: $got" ;; esac
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 10; shot space_waiting; listing space_waiting 40
films_page waiting "Put them back"

# the day
echo "INFO recorder services: $(adb shell "dumpsys activity services $PKG" | grep -E "ServiceRecord|isForeground" | tr -d '\r' | tr '\n' ' ')"
got=$(takes run); echo "$got" | tail -2
echo "$got" | grep -q "trashed 0 .*waiting 4" && say "VERDICT PASS day: nothing goes before its day" || say "VERDICT FAIL day"
got=$(takes run --el ahead_h 25); echo "$got" | tail -2
left=$(adb shell "find $FILES/FadCam $FILES/Joy\ Creator -name 'TEST fr2d*'" | grep -c TEST)
binned=$(adb shell "find $FILES/Trash -type f" | grep -c TEST)
check trashed && [ "$left" = 0 ] && [ "$binned" = 4 ] && say "VERDICT PASS trash: the originals are in the app's Trash" || say "VERDICT FAIL trash: left $left, in Trash $binned"

# back again, out of the Trash
got=$(takes back); echo "$got" | tail -2
inside=$(adb shell "find $FILES/FadCam $FILES/Joy\ Creator -name 'TEST fr2d*'" | grep -c TEST)
out=$(adb shell "ls $D/" | grep -c TEST)
check back && [ "$inside" = 4 ] && [ "$out" = 0 ] && ! grep -q "content:" "$W/all.json" \
    && say "VERDICT PASS back: four films inside again, projects name them, the folder is empty" || say "VERDICT FAIL back: inside $inside, in the folder $out"

# little room: 500 MB stay free, so 510 MB free holds the three small ones and not the big one
got=$(takes move --el free_mb 510); echo "$got" | tail -2
check room && echo "$got" | grep -q "copied 3 .*left 1" && say "VERDICT PASS room: what fits goes, the big one waits" || say "VERDICT FAIL room"
adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 10; shot space_room; listing space_room 40
adb shell "cat $D/.joycreator/Moved\ recordings.txt" | tee "$OUT/words.txt"
real=$(adb shell "ls -l $FILES/FadCam/Camera/Back/" | grep -c "a real one.mp4\|TEST of another lane.mp4")
[ "$real" = 2 ] && say "VERDICT PASS real: the two films that are not ours never moved" || say "VERDICT FAIL real: it is gone"
if adb logcat -d -b crash | grep -q "$PKG"; then say "VERDICT FAIL crash"; adb logcat -d -b crash | head -40; else say "VERDICT PASS no crash"; fi
