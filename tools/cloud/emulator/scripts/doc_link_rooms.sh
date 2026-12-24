# DOC-1w walk: a document's links outside the Library's own Read page. (1) Read: the painted page has words for a screen
# reader, each link one of its own; a Hebrew list's bullets and a Hebrew quote's bar stand on the right (picture). (2) JoyBrush:
# a document board's menu lists the links, and a finger on one opens its note over the drawing; Back returns. (3) Studio: the
# document drawer's Outline lists the links and opens them; a note that is not there is offered.
. "$HERE_LIB/lib_app.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$*" | tee -a "$RES"; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
want() { if has "$2"; then say "PASS $1"; else say "FAIL $1: no '$2'"; fi; }
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
he='וירא אלהים את האור כי טוב'
{ printf '# Link rooms\n\n'; for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do printf '[[zzOther|every word of this long line leads to the other note, wherever a finger lands on it]]\n\n'; done
  printf 'Still to write: [[Not written yet]].\n'; } > /tmp/links.md
printf '# %s\n\n- %s\n- %s\n  - %s\n\n1. %s\n2. %s\n\n- [ ] %s\n- [x] %s\n\n> %s\n>> %s\n\n- an English line\n\n> an English quote\n\nSee [[zzOther|the other note]].\n' \
    "$he" "$he" "$he" "$he" "$he" "$he" "$he" "$he" "$he" "$he" > /tmp/ivrit.md
printf '# The other note\n\nYou are here.\n' > /tmp/other.md
adb push /tmp/links.md "$F/zzLinks.md" >/dev/null
adb push /tmp/ivrit.md "$F/zzIvritList.md" >/dev/null
adb push /tmp/other.md "$F/zzOther.md" >/dev/null
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
rowxy() { adb logcat -d -s LibraryDoor:I | tr -d '\r' | grep -o "row $1[^@]* at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //'; }
opened() { adb logcat -d -s DocLinks:I | grep -q "link opens zzOther.md"; }

# ---- 1. the Library's Read page
adb logcat -c
adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room library --ez all true -e q zzIvritList --ez sheet true >/dev/null; settle 12
xy=$(rowxy Open); [ -n "$xy" ] && adb shell input tap "${xy%,*}" "${xy#*,}"; settle 6
tap_text "Read it as a page" >/dev/null 2>&1; settle 5; shot read_hebrew
want "a screen reader hears the page's words" "an English line"
want "a screen reader hears a link by its name" "the other note, link"

# ---- 2. JoyBrush: a finger moves the page once a pen has been seen
adb shell am force-stop "$PKG"
printf "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <boolean name=\"penSeen\" value=\"true\" />\n</map>\n" > /tmp/pen.xml
adb push /tmp/pen.xml /data/local/tmp/pen.xml >/dev/null; adb shell chmod 644 /data/local/tmp/pen.xml
adb shell "run-as $PKG cp /data/local/tmp/pen.xml shared_prefs/joybrush.canvas.xml"
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null; settle 14
tap_text "=Tools" >/dev/null 2>&1 || tap_text "Tools" >/dev/null 2>&1; settle 3
tap_text "=Document board" >/dev/null 2>&1 || tap_text "Document board" >/dev/null 2>&1; settle 3
swipe 300 900 800 1500 600; settle 4
tap_text "zzLinks" >/dev/null 2>&1; settle 5
tap_text "=Apply" >/dev/null 2>&1; settle 4; shot board_made; dump board_made
adb logcat -c
if tap_text "Unlocked:" >/dev/null 2>&1; then echo "locked"; else echo "no lock button"; fi; settle 2
python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -60
tap 550 1200; settle 6; shot board_tapped
if opened; then say "PASS a finger on a board's link opens its note"; else say "FAIL a finger on a board's link opens nothing"; adb logcat -d -s JoyBrushHiddenTap:I | tail -5; fi
want "the note shows" "zzOther.md"
key 4; settle 4; shot board_back
want "Back returns to the drawing" "Tools"
adb logcat -c
tap_text "The document: its look" >/dev/null 2>&1; settle 3; shot board_menu; dump board_menu
if tap_text "Links on this page" >/dev/null 2>&1; then
    settle 2; shot board_links; tap_text "Not written yet" >/dev/null 2>&1; settle 5; shot board_missing
    want "a note that is not there is offered over the drawing" "No note called"
    tap_text "=Not now" >/dev/null 2>&1; settle 3
    want "Not now returns to the drawing" "Tools"
else say "FAIL the board's menu lists no links"; fi

# ---- 3. Studio
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/com.fadcam.MainActivity" >/dev/null 2>&1; settle 8
through_intro; settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1 || { shot no_blank; say "FAIL setup: no Blank audio project"; }
settle 10
SIZE=$(adb shell wm size | grep -o "[0-9]*x[0-9]*" | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
shot studio_new
# Studio is full screen: reading it brings Android's bar up over the bottom for some seconds, and the bar takes the tap
late() { local xy; dump; xy=$(python3 "$HERE_LIB/uia.py" tap /tmp/ui.xml "$1"); settle 6; [ -n "$xy" ] && adb shell input tap $xy; }
late tool_add_asset; settle 4; shot studio_add
for i in 1 2 3 4; do   # the Add sheet is longer than a small screen
    has "Choose a document" && break
    late "=Document" || swipe $((W / 2)) $((H * 85 / 100)) $((W / 2)) $((H * 60 / 100)) 500; settle 5
done
shot studio_picker
late "zzLinks"; settle 8; shot studio_drawer
for i in 1 2 3; do adb shell "debuggerd -j \$(pidof $PKG)" > "$OUT/threads_$i.txt" 2>&1; settle 8; done   # what keeps the folder's thread
for i in 1 2 3 4 5; do late "=Outline"; settle 5; has "Links in this document" && break; done
shot studio_outline
want "Studio's Outline lists the links" "Links in this document"
adb logcat -c
late "every word of this long line"; settle 6; shot studio_note
if opened; then say "PASS a link opens from Studio"; else say "FAIL a link does not open from Studio"; fi
key 4; settle 4; shot studio_back
want "Back returns to the drawer" "Links in this document"
adb logcat -d -b crash | grep -A12 "FATAL EXCEPTION" | head -30 | tee /tmp/crash.txt
[ -s /tmp/crash.txt ] && say "FAIL a crash" || say "PASS no crash"
say "DONE document links: $(grep -c '^FAIL' "$RES") fail"
