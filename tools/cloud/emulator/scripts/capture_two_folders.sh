# FR2-d step 1 (12-11): with no Joy Creator folder chosen, new takes go to the app's files/Joy Creator/ and the takes made
# before, in files/FadCam/, are still listed in the Library and still open. Named capture_* so the emulated camera is on.
# Steps: a camera take (where did it land?); a copy of it put in files/FadCam/Camera/Back/ as an old take
# "Camera 2026-11-01 10.00.mp4"; the app restarted; the Library must list the old take and a tap must open it.
# VERDICT lines: new-place, listed, opens.
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
FILES="/sdcard/Android/data/$PKG/files"
OLD="$FILES/FadCam/Camera/Back"
OLDNAME="Camera 2026-11-01 10.00.mp4"
names() { adb shell "find $FILES -type f -name '*.mp4' 2>/dev/null" | tr -d '\r' | sort; }
front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | sed 's/.*{//'; }
open_capture() { adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 8; }
dismiss() { for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done; }
at() { local b; b=$(python3 "$HERE_LIB/uia.py" list "$OUT/ui_$1.xml" 2>/dev/null | grep -m1 -F "$2" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),'); [ -n "$b" ] || return 1; set -- $b; tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); }
words() { python3 "$HERE_LIB/uia.py" list /tmp/ui.xml 2>/dev/null; }

# 1. a take: where does it land?
through_intro
settle 2
open_capture; dismiss
tap_text "Hide the picture" >/dev/null 2>&1; settle 3
dump >/dev/null 2>&1; cp /tmp/ui.xml "$OUT/ui_cap.xml"
names > /tmp/before.txt
tap_text "Show the picture" >/dev/null 2>&1; settle 2
at cap "Start recording" || { say "VERDICT FAIL setup: no record button (see ui_cap.xml)"; exit 0; }
settle 8
at cap "Start recording"; settle 8
names > /tmp/after.txt
new=$(comm -13 /tmp/before.txt /tmp/after.txt | head -1)
echo "INFO the take: $new"
case "$new" in
    "$FILES/Joy Creator/"*) say "VERDICT PASS new-place: the take is in files/Joy Creator/ (${new#$FILES/})" ;;
    "$FILES/FadCam/"*) say "VERDICT FAIL new-place: the take still goes to files/FadCam/ (${new#$FILES/})" ;;
    "") say "VERDICT FAIL setup: the take left no file"; exit 0 ;;
    *) say "VERDICT FAIL new-place: the take is somewhere else (${new#$FILES/})" ;;
esac

# 2. an old take in files/FadCam (a copy of this one, dated 1 November)
adb shell "mkdir -p '$OLD' && cp '$new' '$OLD/$OLDNAME' && touch -t 202611011000 '$OLD/$OLDNAME'"
adb shell "ls -l '$OLD/'" | tr -d '\r' | sed 's/^/INFO old folder: /'
adb shell am force-stop "$PKG"; settle 2
launch_app; settle 9
tap_text "Open the library" >/dev/null 2>&1; settle 6
shot library
found=""
for k in 1 2 3 4 5 6; do
    dump "lib_$k" >/dev/null 2>&1; cp /tmp/ui.xml "$OUT/ui_lib_$k.xml"
    if words | grep -qE "Camera 2026-11-01|2026-11-01 10.00"; then found=$k; break; fi
    swipe 540 1700 540 900 400; settle 2
done
words | head -40 > "$OUT/library_words.txt"
if [ -n "$found" ]; then shot library_old_take; say "VERDICT PASS listed: the Library lists the old take from files/FadCam ($(words | grep -m1 -oE 'Camera 2026-11-01[^|]*'))"
else say "VERDICT FAIL listed: the old take from files/FadCam is not in the Library (library_words.txt)"; fi

# 3. it opens: a tap on the card's title, read fresh (the list may have moved since); then the Library must have gone
if [ -n "$found" ]; then
    dump lib_now >/dev/null 2>&1
    tap_text "=Camera 2026-11-01 10.00" >/dev/null 2>&1 || tap_text "Camera 2026-11-01 10.00" >/dev/null 2>&1
    settle 6
    shot old_take_open
    dump opened >/dev/null 2>&1; cp /tmp/ui.xml "$OUT/ui_opened.xml"
    words | head -30 > "$OUT/opened_words.txt"
    echo "INFO front after: $(front)"
    if words | grep -q "Search by name"; then say "VERDICT FAIL opens: still on the Library after a tap on the old take (old_take_open.png)"
    else say "VERDICT PASS opens: a tap on the old take opens it (opened_words.txt: $(head -3 "$OUT/opened_words.txt" | tr '\n' ' ' | cut -c1-120))"; fi
fi
