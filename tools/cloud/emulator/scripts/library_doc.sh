# DOC-1c: plain documents in the Library. A .md's card shows its words (title + first lines), Open goes to Joy
# Creator's own editor, opening and leaving without an edit keeps the file byte for byte, an edit is saved keeping the
# file's BOM and CRLF line ends, the Read side draws the words as a page (2b), the Documents chip's New document makes Untitled.md, and words shared with no file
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
adb push /tmp/doc.md "$F/zzDOCTEST.md" >/dev/null
SUM0=$(adb shell md5sum "$F/zzDOCTEST.md" | cut -d' ' -f1)
echo "md5 before: $SUM0"

# 1. the card: words, not a glyph
adb shell am start -n "$DOOR" -e room library --ez all true -e q DOCTEST >/dev/null; settle 12
shot doc_card
if dump_has "Wet on wet"; then echo "CHECK card shows the document's title: PASS"; else echo "CHECK card shows the document's title: LOOK (doc_card.png)"; fi
key 4; settle 2

# 2. Open from the sheet: the editor, then back without an edit
adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q DOCTEST --ez sheet true >/dev/null; settle 12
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
SUM1=$(adb shell md5sum "$F/zzDOCTEST.md" | cut -d' ' -f1)
if [ "$SUM0" = "$SUM1" ]; then echo "CHECK open and leave without an edit keeps the file byte for byte: PASS"; else echo "CHECK open and leave without an edit keeps the file byte for byte: FAIL ($SUM1)"; fi

# 2b. Read: the words as a page drawn by the shared document drawer; reading writes nothing; the side is remembered
open_doc() {
    adb logcat -c
    adb shell am start -n "$DOOR" -e room library --ez all true -e q DOCTEST --ez sheet true >/dev/null; settle 12
    local xy; xy=$(adb logcat -d -s LibraryDoor:I | grep -o "row Open at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //')
    [ -n "$xy" ] && adb shell input tap ${xy%,*} ${xy#*,}
    settle 6
}
open_doc
adb logcat -c
if tap_text "Read it as a page" >/dev/null 2>&1; then echo "CHECK the editor has the Read side: PASS"; else echo "CHECK the editor has the Read side: FAIL"; fi
settle 4
shot doc_read
adb logcat -d -s DocRead:I | tr -d '\r' | tee /tmp/docread.txt
if grep -q "shown look=clean-dark lines=[1-9]" /tmp/docread.txt; then echo "CHECK Read lays the words out as a page ($(grep -o 'lines=[0-9]*' /tmp/docread.txt | tail -1)): PASS"; else echo "CHECK Read lays the words out as a page: FAIL"; fi
# The page gives its words to the screen reader (DOC-1w), so the marks are what must be gone.
if dump_has "three *tricks*"; then echo "CHECK Read hides the plain words: FAIL"; else echo "CHECK Read hides the plain words: PASS"; fi
SIZE=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${SIZE%x*}; H=${SIZE#*x}
adb shell input swipe $((W / 2)) $((H * 3 / 4)) $((W / 2)) $((H / 4)) 300; settle 2
shot doc_read_scrolled
key 4; settle 4
SUM2=$(adb shell md5sum "$F/zzDOCTEST.md" | cut -d' ' -f1)
if [ "$SUM0" = "$SUM2" ]; then echo "CHECK reading keeps the file byte for byte: PASS"; else echo "CHECK reading keeps the file byte for byte: FAIL ($SUM2)"; fi
open_doc
if adb logcat -d -s DocRead:I | grep -q "side read"; then echo "CHECK the Read side is remembered: PASS"; else echo "CHECK the Read side is remembered: FAIL"; fi
shot doc_read_again
tap_text "Edit the words" >/dev/null 2>&1; settle 3
if dump_has "Today: three"; then echo "CHECK Edit shows the plain words again: PASS"; else echo "CHECK Edit shows the plain words again: FAIL (doc_edit_again.png)"; fi
shot doc_edit_again
key 4; settle 4

# 3. an edit is saved, keeping the BOM and CRLF
adb logcat -c
adb shell am start -n "$DOOR" -e room library --ez all true -e q DOCTEST --ez sheet true >/dev/null; settle 12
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
adb shell cat "$F/zzDOCTEST.md" > /tmp/doc_after.md
cat /tmp/doc_after.md | tr -d '\r'
if grep -q "Added line" /tmp/doc_after.md; then echo "CHECK the edit is saved: PASS"; else echo "CHECK the edit is saved: FAIL"; fi
if [ "$(head -c 3 /tmp/doc_after.md | od -An -tx1 | tr -d ' \n')" = "efbbbf" ]; then echo "CHECK byte-order mark kept: PASS"; else echo "CHECK byte-order mark kept: FAIL"; fi
CR=$(tr -cd '\r' < /tmp/doc_after.md | wc -c); LF=$(tr -cd '\n' < /tmp/doc_after.md | wc -c)
if [ "$CR" -ge 7 ] && [ "$CR" -eq "$LF" ]; then echo "CHECK CRLF line ends kept ($CR of $LF): PASS"; else echo "CHECK CRLF line ends kept ($CR of $LF): FAIL"; fi
EARLIER=$(adb shell find "$F/.joycreator" -path '*Versions*' -name '*DOCTEST*' 2>/dev/null | tr -d '\r' | head -1)
if [ -n "$EARLIER" ]; then echo "CHECK the replaced copy is kept as an earlier version: PASS ($EARLIER)"; else echo "CHECK the replaced copy is kept as an earlier version: LOOK (none found by name)"; fi

# 4. New document from the Documents chip
adb shell am start -n "$DOOR" -e room library -e kind documents >/dev/null; settle 10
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
