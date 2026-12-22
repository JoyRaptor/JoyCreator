# Edge hunt 12-22: a toddler, a first-timer and a pro in a hurry, in the lobby, Library, player, Settings, Recently deleted.
#   1 hundreds of files, odd names, an empty and a damaged video: listed, opened, no crash
#   2 rename to nothing / to a taken name / to one with a slash; Back out of each
#   3 kill the app in the middle of a trash and of a rename: the file is in exactly one place
#   4 the folder renamed away while the app is open, then put back: the app says so, and nothing is judged deleted
#   5 mash: 150 random taps and Backs on each screen, rotating as it goes
# Each check writes PASS/FAIL/LOOK in result.txt. Emulator only (rotates, kills). Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
crashes() { adb logcat -d -b crash | grep -c "FATAL EXCEPTION"; }
C0=0
calm() { local n; n=$(crashes); if [ "$n" -gt "$C0" ]; then say "FAIL $1: $((n - C0)) crash(es)"; adb logcat -d -b crash | tail -45 > "$OUT/crash_$(echo "$1" | tr -c 'A-Za-z0-9\n' _).txt"; else say "PASS $1: no crash"; fi; C0=$n; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | tr -d '\r'; }
overlay() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --es open_overlay "$1" >/dev/null 2>&1; settle "${2:-6}"; }
seen() { dump "${2:-}"; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-40}"; }
where_is() { adb shell "find $F -name '*$1*' -type f 2>/dev/null" | tr -d '\r'; }

adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
command -v ffmpeg >/dev/null 2>&1 || sudo apt-get install -y -q ffmpeg >/dev/null 2>&1
ffmpeg -loglevel error -y -f lavfi -i "testsrc2=size=320x180:rate=15:duration=4" -f lavfi -i "sine=frequency=440:duration=4" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest /tmp/e.mp4
adb shell mkdir -p "$F/Clips"
adb push /tmp/e.mp4 "$F/Clips/TEST one.mp4" >/dev/null

# 1 ---------------------------------------------------------------------------
adb shell "cd $F/Clips && for i in \$(seq 1 300); do cp 'TEST one.mp4' \"TEST many \$i.mp4\"; done"
adb shell "cd $F/Clips && cp 'TEST one.mp4' 'TEST 100% #1 & co.mp4' && cp 'TEST one.mp4' \"TEST it's (final) [v2]+.mp4\" && cp 'TEST one.mp4' 'TEST 赤ちゃん 🎨 ñ.mp4' && cp 'TEST one.mp4' '.TEST hidden.mp4' && cp 'TEST one.mp4' 'TEST noext' && : > 'TEST empty.mp4' && head -c 3000 'TEST one.mp4' > 'TEST broken.mp4'"
adb shell am force-stop "$PKG"; settle 1; launch_app; settle 9
T0=$(date +%s); overlay library 1; wait_for "TEST" 60 && say "PASS 300 files: the Library lists something after $(($(date +%s) - T0)) s" || say "FAIL 300 files: nothing listed in 60 s"
settle 10; shot many; listing many
for k in 1 2 3 4 5; do swipe 540 1800 540 300 120; done; settle 3; shot many_flung; calm "300 files, flung"
for n in "100% #1" "it's (final)" "ñ" "noext" "empty" "broken"; do
    overlay library 4; tap_text "Search" >/dev/null 2>&1; settle 2
    adb shell am broadcast -a none >/dev/null 2>&1
    case "$n" in "ñ") q="many 300"; ;; *) q=$(echo "$n" | tr -cd 'A-Za-z0-9 ' | sed 's/^ *//' | cut -c1-8 | sed 's/ /%s/g') ;; esac
    adb shell input text "$q"; settle 3
    tag=$(echo "$n" | tr -cd 'A-Za-z0-9'); shot "find_$tag"
    if tap_text "TEST $n" >/dev/null 2>&1; then settle 6; shot "open_$tag"; listing "open_$tag" 14; calm "open '$n'"; else say "LOOK '$n' not found by a search for '$q' (find_$tag)"; fi
    key 4; settle 2; key 4; settle 1
done

# 2 ---------------------------------------------------------------------------
adb shell am force-stop "$PKG"; adb shell "rm -f $F/Clips/TEST?many*"; adb push /tmp/e.mp4 "$F/Clips/TEST two.mp4" >/dev/null
launch_app; settle 9; overlay library 8; shot few; listing few
rename_to() { # rename_to <from> <keys typed after clearing> <tag>
    overlay library 5; hold_text "$1" 1200; settle 3
    tap_text "=Rename" >/dev/null 2>&1 || tap_text "Rename" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Rename" >/dev/null 2>&1; }
    settle 3; key 123; adb shell "input keyevent $(printf '67 %.0s' $(seq 1 60))" >/dev/null 2>&1
    [ -n "$2" ] && adb shell input text "$2"; settle 1; shot "rename_$3"
    tap_text "=Rename" >/dev/null 2>&1 || tap_text "=Save" >/dev/null 2>&1 || tap_text "=OK" >/dev/null 2>&1 || tap_text "=Done" >/dev/null 2>&1
    settle 4; shot "renamed_$3"; listing "renamed_$3" 18; key 4; settle 1; key 4; settle 1
}
rename_to "TEST two" "" empty; [ -n "$(where_is 'TEST two.mp4')" ] && say "PASS rename to nothing: the file keeps its name" || say "FAIL rename to nothing lost the name: $(adb shell ls $F/Clips | tr '\n' ' ')"
rename_to "TEST two" "TEST%sone" taken
n=$(adb shell "ls $F/Clips/*.mp4" | tr -d '\r' | grep -cE 'TEST (one|two)'); [ "$n" -ge 2 ] && say "PASS rename to a taken name: both files are still there" || say "FAIL rename to a taken name: $n of 2 left"
adb shell "ls -l $F/Clips" | tee "$OUT/clips_after_rename.txt"
rename_to "TEST two" "a/b" slash; adb shell "ls -lR $F/Clips" | tee "$OUT/clips_after_slash.txt"; calm "renames"

# 3 ---------------------------------------------------------------------------
adb push /tmp/e.mp4 "$F/Clips/TEST kill.mp4" >/dev/null; adb shell am force-stop "$PKG"; launch_app; settle 8; overlay library 8
hold_text "TEST kill" 1200; settle 3; tap_text "Move to Trash" >/dev/null 2>&1 || { swipe 540 1700 540 700 300; settle 1; tap_text "Move to Trash" >/dev/null 2>&1; }
settle 1; tap_text "Tap again" >/dev/null 2>&1; adb shell am force-stop "$PKG"; settle 2
w=$(where_is "TEST kill"); echo "$w"; [ "$(echo "$w" | grep -c .)" = 1 ] && say "PASS killed in the middle of a trash: the file is in one place ($w)" || say "FAIL killed in the middle of a trash: $w"
launch_app; settle 9; overlay trash 6; shot trash_after_kill; listing trash_after_kill
case "$w" in */.*) seen "TEST kill" && say "PASS it is listed in Recently deleted" || say "FAIL it is in the trash folder but Recently deleted does not list it" ;; *) overlay library 6; seen "TEST kill" && say "PASS it is still in the Library" || say "FAIL it is in neither list" ;; esac

# 4 ---------------------------------------------------------------------------
adb shell am force-stop "$PKG"; launch_app; settle 9
tap_text "=Start one" >/dev/null 2>&1 || tap_text "=New" >/dev/null 2>&1; settle 3; tap_text "Blank audio project" >/dev/null 2>&1; settle 12; key 4; settle 6
before=$(adb shell "run-as $PKG ls files/faditor/projects" | tr -d '\r' | wc -l)
adb shell mv "$F" "${F}_away"; settle 2
overlay library 8; shot folder_gone_library; listing folder_gone_library
overlay trash 5; shot folder_gone_trash; listing folder_gone_trash 14
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 7; shot folder_gone_space; listing folder_gone_space 30; key 4; settle 1
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.BackupActivity" >/dev/null; settle 5; shot folder_gone_backup; listing folder_gone_backup 30; key 4; settle 1
adb shell am force-stop "$PKG"; launch_app; settle 10; shot folder_gone_relaunch; listing folder_gone_relaunch 30; front
[ "$(adb shell ls -d $F 2>/dev/null | grep -c JoyCreatorTest)" = 0 ] || say "LOOK the app made a new empty folder in place of the missing one: $(adb shell ls -a $F | tr '\n' ' ')"
adb shell "rm -rf $F.x; [ -d $F ] && mv $F $F.x; mv ${F}_away $F"; settle 2
adb shell am force-stop "$PKG"; launch_app; settle 10; overlay library 8; shot folder_back; listing folder_back
after=$(adb shell "run-as $PKG ls files/faditor/projects" | tr -d '\r' | wc -l)
[ "$after" -ge "$before" ] && say "PASS folder gone and back: projects in the app $before before, $after after" || say "FAIL folder gone and back: projects in the app $before before, $after after"
seen "TEST one" && say "PASS folder back: its files are listed again" || say "FAIL folder back: TEST one is not listed"
calm "folder gone and back"

# 5 ---------------------------------------------------------------------------
mash() { # mash <name>: random taps, holds and Backs, turning the screen now and then; the same seed every run
    adb shell "RANDOM=$2; i=0; while [ \$i -lt 150 ]; do r=\$((RANDOM % 20)); x=\$((RANDOM % 1080)); y=\$((70 + RANDOM % 1960)); if [ \$r = 0 ]; then input keyevent 4; elif [ \$r = 1 ]; then input swipe \$x \$y \$x \$y 700; elif [ \$r = 2 ]; then input swipe \$x \$y \$((RANDOM % 1080)) \$((70 + RANDOM % 1960)) 120; elif [ \$r = 3 ]; then settings put system user_rotation \$((RANDOM % 2)); else input tap \$x \$y; fi; i=\$((i + 1)); done" >/dev/null 2>&1
    adb shell settings put system user_rotation 0; settle 2; shot "mash_$1"; echo "after mash $1: $(front)"; calm "mashing the $1"
    adb shell am force-stop "$PKG"; settle 1; launch_app; settle 8
}
ADB_TIMEOUT=240
adb shell settings put system accelerometer_rotation 0
adb shell am force-stop "$PKG"; launch_app; settle 8; mash lobby 11
overlay library; mash library 22
overlay trash; mash trash 33
overlay settings; mash settings 44
overlay library; tap_text "TEST one" >/dev/null 2>&1; settle 4; mash player 55
adb shell am start -n "$PKG/com.fadcam.joyfolder.studio.SpaceActivity" >/dev/null; settle 5; mash space 66
adb logcat -d -b crash > "$OUT/crash-buffer.txt"
adb logcat -d | grep -E "ANR in $PKG" | head -5 | tee "$OUT/anr.txt"; [ -s "$OUT/anr.txt" ] && say "FAIL the app froze (anr.txt)"
cat "$RES"
echo "script done"
