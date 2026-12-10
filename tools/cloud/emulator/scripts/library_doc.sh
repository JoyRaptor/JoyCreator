# DOC-1c: plain documents in the Library. A .md's card shows its words (title + first lines), Open goes to Joy
# Creator's own editor, opening and leaving without an edit keeps the file byte for byte, an edit is saved keeping the
# file's BOM and CRLF line ends, the Documents chip's New document makes Untitled.md, and words shared with no file
# become a new .md. Uses the debug Library door (tag LibraryDoor) for the sheet rows, so no screen dumps are needed.
. "$HERE_LIB/lib_app.sh"
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
settle 3
choose_folder || echo "choose_folder stopped early"
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
# dump_has <needle>: true when the screen holds it (text, description or id)
dump_has() { dump; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv "^0$"; }

printf '\357\273\277# Wet on wet\r\n\r\nToday: three *tricks* for a softer wash.\r\n\r\n| Brush | Size |\r\n|---|---|\r\n| Mop | 12 |\r\n' > /tmp/doc.md
adb push /tmp/doc.md "$F/zz DOC TEST.md" >/dev/null
SUM0=$(adb shell md5sum "$F/zz DOC TEST.md" | cut -d' ' -f1)
echo "md5 before: $SUM0"

# 1. the card: words, not a glyph
adb shell am start -n "$DOOR" -e room library --ez all true -e q "DOC TEST" >/dev/null; settle 12
shot doc_card
if dump_has "Wet on wet"; then echo "CHECK card shows the document's title: PASS"; else echo "CHECK card shows the document's title: LOOK (doc_card.png)"; fi
key 4; settle 2

# 2. Open from the sheet: the editor, then back without an edit
adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q "DOC TEST" --ez sheet true >/dev/null; settle 12
adb logcat -d -s LibraryDoor:I | tee /tmp/doc1.txt
XY=$(grep -o "row Open at [0-9]*,[0-9]*" /tmp/doc1.txt | tail -1 | sed 's/.* at //')
if [ -n "$XY" ]; then echo "CHECK sheet offers Open ($XY): PASS"; adb shell input tap ${XY%,*} ${XY#*,}; else echo "CHECK sheet offers Open: FAIL"; fi
settle 6
shot doc_editor
TOP=$(adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1)
echo "$TOP"
if echo "$TOP" | grep -q DocEditActivity; then echo "CHECK Open goes to the document editor: PASS"; else echo "CHECK Open goes to the document editor: FAIL"; fi
if dump_has "Today: three"; then echo "CHECK editor shows the words: PASS"; else echo "CHECK editor shows the words: LOOK (doc_editor.png)"; fi
key 4; settle 4
SUM1=$(adb shell md5sum "$F/zz DOC TEST.md" | cut -d' ' -f1)
if [ "$SUM0" = "$SUM1" ]; then echo "CHECK open and leave without an edit keeps the file byte for byte: PASS"; else echo "CHECK open and leave without an edit keeps the file byte for byte: FAIL ($SUM1)"; fi

# 3. an edit is saved, keeping the BOM and CRLF
adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q "DOC TEST" --ez sheet true >/dev/null; settle 12
XY=$(adb logcat -d -s LibraryDoor:I | grep -o "row Open at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //')
[ -n "$XY" ] && adb shell input tap ${XY%,*} ${XY#*,}
settle 6
# tap low in the page: the cursor goes to the end of the words
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
adb shell input tap $((W / 2)) $((H * 3 / 4)); settle 2
adb shell input keyevent 123; settle 1
adb shell input text "Added%sline"; settle 2
shot doc_edited
key 4; settle 1; key 4; settle 5
adb shell cat "$F/zz DOC TEST.md" > /tmp/doc_after.md
cat /tmp/doc_after.md | tr -d '\r'
if grep -q "Added line" /tmp/doc_after.md; then echo "CHECK the edit is saved: PASS"; else echo "CHECK the edit is saved: FAIL"; fi
if [ "$(head -c 3 /tmp/doc_after.md | od -An -tx1 | tr -d ' \n')" = "efbbbf" ]; then echo "CHECK byte-order mark kept: PASS"; else echo "CHECK byte-order mark kept: FAIL"; fi
CR=$(tr -cd '\r' < /tmp/doc_after.md | wc -c); LF=$(tr -cd '\n' < /tmp/doc_after.md | wc -c)
if [ "$CR" -ge 7 ] && [ "$CR" -eq "$LF" ]; then echo "CHECK CRLF line ends kept ($CR of $LF): PASS"; else echo "CHECK CRLF line ends kept ($CR of $LF): FAIL"; fi
EARLIER=$(adb shell find "$F/.joycreator" -path '*versions*' -name '*DOC TEST*' 2>/dev/null | tr -d '\r' | head -1)
if [ -n "$EARLIER" ]; then echo "CHECK the replaced copy is kept as an earlier version: PASS ($EARLIER)"; else echo "CHECK the replaced copy is kept as an earlier version: LOOK (none found by name)"; fi

# 4. New document from the Documents chip
adb shell am start -n "$DOOR" -e room library >/dev/null; settle 10
tap_text "=Documents" >/dev/null 2>&1 || tap_text "Documents" >/dev/null 2>&1; settle 3
shot documents_chip
tap_text "New document" >/dev/null 2>&1; settle 6
shot new_document
if adb shell ls "$F" | tr -d '\r' | grep -qx "Untitled.md"; then echo "CHECK New document makes Untitled.md: PASS"; else echo "CHECK New document makes Untitled.md: FAIL"; fi
TOP=$(adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1)
if echo "$TOP" | grep -q DocEditActivity; then echo "CHECK New document opens the editor: PASS"; else echo "CHECK New document opens the editor: FAIL"; fi
adb shell input text "Shot%slist"; settle 2
key 4; settle 1; key 4; settle 5
if adb shell cat "$F/Untitled.md" | grep -q "Shot list"; then echo "CHECK words typed in a new document are saved: PASS"; else echo "CHECK words typed in a new document are saved: FAIL"; fi

# 5. words shared with no file become a new .md
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "Groceries" \
  -n "$PKG/com.fadcam.joyfolder.studio.ShareInActivity" >/dev/null; settle 8
shot share_text
if adb shell ls "$F" | tr -d '\r' | grep -qx "Groceries.md"; then echo "CHECK shared words saved as Groceries.md: PASS"; else echo "CHECK shared words saved as Groceries.md: FAIL"; fi
if dump_has "Open the document"; then echo "CHECK the result offers Open the document: PASS"; else echo "CHECK the result offers Open the document: LOOK (share_text.png)"; fi
key 4; settle 2
echo "script done"
