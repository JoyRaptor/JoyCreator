# DOC-1v walk: a document's links (a note, a heading in it, a heading here, a missing note made and then found), Back to the
# same place, "Film this" from the Library, Hebrew on the teleprompter's ticker (alone, with English, inside English, folded,
# mirrored) and the little pictures in JoyBrush's Look menu. On a build without DOC-1v the same walk is the "before".
# Named capture_* so emulator.yml turns the emulated camera on. A drawn page cannot be read by uiautomator: the Read side
# logs where each link stands (tag DocRead, debug builds).
. "$HERE_LIB/lib_app.sh"
say() { echo "$*" | tee -a "$OUT/result.txt"; }
F=/sdcard/Documents/JoyCreatorTest
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS WRITE_EXTERNAL_STORAGE READ_EXTERNAL_STORAGE; do
    adb shell pm grant "$PKG" "android.permission.$p" >/dev/null 2>&1
done
adb shell mkdir -p "$F/Talks"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"

LONG=$(for i in 1 2 3 4 5 6 7 8 9; do printf 'Paragraph %d of the talk. The boat goes out before the light, and the light is on the water when it comes back in.\n\n' $i; done)
printf '# Light talk\n\nBefore this, read [[zzGenesis]].\n\nThe verse is in [[zzgenesis#The verse|Genesis, the verse]].\n\nStill to write: [[Notes on light]].\n\nJump to [[#The end]].\n\n%s\n\n## The end\n\nThank you.\n\n%s\n' "$LONG" "$LONG" > /tmp/a.md
printf '# Genesis notes\n\nSee also [[zzLightTalk]].\n\n%s\n\n## The verse\n\nוַיֹּאמֶר אֱלֹהִים יְהִי אוֹר וַיְהִי־אוֹר\n\n%s\n' "$LONG" "$LONG" > /tmp/b.md
printf 'בראשית ברא אלהים את השמים ואת הארץ.\n\nהסרט נעשה עם Joy Creator בשנת 2026, ביום טוב (כמעט).\n\nויאמר אלהים יהי אור, ויהי אור!\n\n%s\n' "$(for i in 1 2 3 4 5 6; do printf 'וירא אלהים את האור כי טוב.\n\n'; done)" > /tmp/h.md
printf 'The words יהי אור mean "let there be light", and אור גדול is a great light (אור טוב) for all.\n\nThen he read it whole: בראשית ברא אלהים את השמים ואת הארץ והארץ היתה תהו ובהו וחשך על פני תהום and he closed the book.\n\n%s\n' "$LONG" > /tmp/m.md
adb push /tmp/a.md "$F/zzLightTalk.md" >/dev/null
adb push /tmp/b.md "$F/Talks/zzGenesis.md" >/dev/null
adb push /tmp/h.md "$F/zzIvrit.md" >/dev/null
adb push /tmp/m.md "$F/zzMixed.md" >/dev/null

rowxy() { adb logcat -d -s LibraryDoor:I | tr -d '\r' | grep -o "row $1[^@]* at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //'; }
sheet() { adb logcat -c; adb shell am start -n "$DOOR" -e room library --ez all true -e q "$1" --ez sheet true >/dev/null; settle 12; }
linkxy() { adb logcat -d -s DocRead:I | tr -d '\r' | grep -F "link $1 at " | tail -1 | sed 's/.* at //'; }
tapxy() { [ -n "$1" ] && adb shell input tap "${1%,*}" "${1#*,}"; }
docs() { adb shell dumpsys activity activities | grep -c "Hist.*DocEditActivity"; }
follow() { tapxy "$(linkxy "$1")"; settle 6; }

# ---- the links
sheet zzLightTalk; shot lib_1_sheet
tapxy "$(rowxy Open)"; settle 6
tap_text "Read it as a page" >/dev/null 2>&1; settle 5; shot lib_2_read
adb logcat -d -s DocRead:I | tr -d '\r' | grep "link " | tail -8
adb logcat -c -b main; tap_text "Edit the words" >/dev/null 2>&1; settle 2; tap_text "Read it as a page" >/dev/null 2>&1; settle 4
follow zzGenesis; shot lib_3_note
if adb logcat -d -s DocLinks:I | grep -q "link opens Talks/zzGenesis.md" && [ "$(docs)" -ge 2 ]; then say "PASS a tapped link opens its note"; else say "FAIL a tapped link does not open its note"; fi
key 4; settle 4; shot lib_4_back
dump back >/dev/null
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "zzLightTalk.md" | grep -qv '^0$'; then say "PASS Back returns to the page the link was on"; else say "FAIL Back does not return to the page the link was on"; fi
follow "zzgenesis#The verse"; shot lib_5_heading_there
if adb logcat -d -s DocRead:I | grep -q "at heading The verse"; then say "PASS a link to a heading opens the note at that heading"; else say "FAIL a link to a heading does not open there"; fi
key 4; settle 4
follow "#The end"; shot lib_6_heading_here
if adb logcat -d -s DocRead:I | grep -q "at heading The end"; then say "PASS a heading on this page is scrolled to"; else say "FAIL a heading on this page is not scrolled to"; fi
key 4; settle 3; shot lib_7_back_to_top
if [ "$(docs)" -ge 1 ]; then say "PASS Back after a heading goes back up, not out"; else say "FAIL Back after a heading left the document"; fi
follow "Notes on light"; shot lib_8_missing
dump missing >/dev/null
if python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "No note called" | grep -qv '^0$'; then say "PASS a missing note is said and offered"; else say "FAIL a missing note says nothing"; fi
tap_text "=Start it" >/dev/null 2>&1; settle 6
adb shell input text "Light%sis%sgood"; settle 2; shot lib_9_made
key 4; settle 1; [ "$(docs)" -ge 2 ] && { key 4; settle 4; }
if adb shell cat "'$F/Notes on light.md'" 2>/dev/null | grep -q "Light is good"; then say "PASS the missing note is made beside the page, with the words typed in it"; else say "FAIL the missing note is not in the folder"; fi
tap_text "Read it as a page" >/dev/null 2>&1; settle 4; adb logcat -c
follow_again=$(linkxy "Notes on light"); [ -n "$follow_again" ] || { tap_text "Edit the words" >/dev/null 2>&1; settle 2; tap_text "Read it as a page" >/dev/null 2>&1; settle 4; }
follow "Notes on light"; shot lib_10_found
if adb logcat -d -s DocLinks:I | grep -q "link opens Notes on light.md"; then say "PASS the same link opens it from then on"; else say "FAIL the same link does not find the new note"; fi

# ---- Film this, and Hebrew on the ticker
film() {   # film <name>: from the Library by "Film this"; without it, the old way round by the prompter's own list
    sheet "$1"; shot "film_$1_sheet"
    local xy; xy=$(rowxy "Film this")
    if [ -n "$xy" ]; then
        adb logcat -c; tapxy "$xy"; settle 9
        for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done
        if adb logcat -d -s Prompter:I | grep -q "script $1.md"; then say "PASS Film this: Capture is up with $1 ready"; else say "FAIL Film this: $1 is not on the teleprompter"; fi
    else
        say "FAIL Film this is not offered for $1"
        adb shell am force-stop "$PKG"
        adb shell am start -n "$PKG/com.fadcam.MainActivity" --ei navigate_to_tab 0 >/dev/null 2>&1; settle 9
        for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; tap_text "=Allow" >/dev/null 2>&1; settle 1; done
        tap_text "Record with the camera" >/dev/null 2>&1; settle 2
        tap_text "Show the teleprompter" >/dev/null 2>&1 || tap_text "Choose the script" >/dev/null 2>&1; settle 5
        tap_text "$1.md" >/dev/null 2>&1 || { tap_text "Choose the script" >/dev/null 2>&1; settle 5; tap_text "$1.md" >/dev/null 2>&1; }; settle 5
    fi
    shot "film_$1_ready"
    tap_text "Hide the picture" >/dev/null 2>&1; settle 3
}
drag() { swipe $((W * $1 / 100)) "$TY" $((W * $2 / 100)) "$TY" 1200; settle 2; }
film zzIvrit
tap_text "Show the words as a ticker" >/dev/null 2>&1; settle 4; shot he_1_start
dump he >/dev/null
TY=$(python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -m1 "Teleprompter:" | grep -o '([0-9]*, [0-9]*, [0-9]*, [0-9]*)' | tr -d '(),' | awk '{print int(($2 + $4) / 2)}'); TY=${TY:-$((H * 20 / 100))}
echo "ticker at y $TY"
drag 15 75; shot he_2_right
if adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -q "Teleprompter:"; then say "PASS a drag on the ticker keeps Capture"; else say "FAIL a drag on the ticker left Capture"; fi
drag 15 75; shot he_3_right; drag 75 15; shot he_4_left_again; drag 75 15; drag 75 15; shot he_5_left
tap_text "Show the words as a column" >/dev/null 2>&1; settle 3; shot he_6_column
tap_text "Show the words as a ticker" >/dev/null 2>&1; settle 3
film zzMixed; shot mix_1_start
drag 80 30; shot mix_2
if adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -q "Teleprompter:"; then say "PASS a drag to the left on the ticker stays in Capture"; else say "FAIL a drag to the left on the ticker changes the room"; fi
drag 80 30; shot mix_3; drag 80 30; shot mix_4; drag 80 30; shot mix_5; drag 80 30; shot mix_6
mirror() { tap_text "Look, size and mirror"; settle 4; shot "$1_sheet"; tap_text "Mirror the words"; settle 2; key 4; settle 3; }
mirror mix_7; shot mix_8_mirrored; drag 30 80; shot mix_9_mirrored_back
film zzIvrit; shot he_7_mirrored; drag 80 30; shot he_8_mirrored_on
mirror he_9; shot he_9_straight_again
adb logcat -d -s Prompter:I | tail -12

# ---- JoyBrush: pictures in the document's Look menu
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 14
tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3
tap_text "=Document board" >/dev/null 2>&1 || tap_text "Document board" >/dev/null 2>&1; settle 3
swipe $((W * 14 / 100)) $((H * 20 / 100)) $((W * 80 / 100)) $((H * 78 / 100)) 900; settle 5
tap_text "zzLightTalk" >/dev/null 2>&1; settle 7
tap_text "=Apply" >/dev/null 2>&1 && settle 4
tap_text "The document: its look" >/dev/null 2>&1; settle 3
tap_text "Look: " >/dev/null 2>&1; settle 3; shot jb_1_looks
tap_text "=Paper" >/dev/null 2>&1; settle 5; shot jb_2_paper
tap_text "The document: its look" >/dev/null 2>&1; settle 3
tap_text "Look: " >/dev/null 2>&1; settle 3; shot jb_3_paper_lit
if adb logcat -d -b crash | grep -q "com.fadcam"; then say "FAIL the app crashed"; adb logcat -d -b crash | tail -40; else say "PASS no crash"; fi
cat "$OUT/result.txt"
