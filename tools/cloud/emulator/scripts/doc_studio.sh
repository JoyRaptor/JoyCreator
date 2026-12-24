# DOC-1j/k/s: a Markdown document on the video in Studio. A test document in the Joy Creator folder; a blank project;
# Add > Document lists it; picking it adds the object and opens its drawer (Document tab: look chips, page background,
# Scroll / Zoom / Aspect rows; Outline tab: the headings, a tap keys Scroll there). Then DocStudioProbe compares the
# preview's view against the export's drawing at 0, 2.5 and 5 s (with a planted wrong-moment fault that must differ).
# Prints VERDICT lines and the probe's CHECK lines; screenshots are the evidence for the look.
. "$HERE_LIB/lib_app.sh"
listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
verdict() { if has "$2"; then echo "VERDICT PASS $1: '$2' shown"; else echo "VERDICT FAIL $1: no '$2'"; fi; }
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

F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F"
{
  printf '# Studio document test\n\nThe words scroll down the video.\n\n'
  for s in 1 2 3 4 5 6; do
    printf '## Part %s\n\n' "$s"
    printf 'Say this line clearly, then pause for a breath before the next one, and keep going for a while.\n\n'
    printf -- '- first point\n- second point\n- [x] done\n\n| Shot | Length |\n|---|--:|\n| Wide | 4 s |\n\n'
  done
} > /tmp/zzDOCSTUDIO.md
adb push /tmp/zzDOCSTUDIO.md "$F/zzDOCSTUDIO.md" >/dev/null

through_intro; settle 3
choose_folder || echo "choose_folder stopped early"
key 4; settle 3; key 4; settle 3
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1
settle 4
tap_text "Record, or bring in a sound" >/dev/null 2>&1 || { shot no_blank; echo "VERDICT FAIL setup: no Blank audio project"; }
settle 10

# Add > Document
tap_text "tool_add_asset" >/dev/null 2>&1; settle 3      # the button: its word is reported off the edge in the full-screen editor
shot add_sheet; listing add_sheet 40
verdict add-row "Document"
tap_text "=Document" >/dev/null 2>&1 || tap_text "Document" >/dev/null 2>&1; settle 6
shot picker; listing picker 30
verdict picker-title "Choose a document"
verdict picker-lists "zzDOCSTUDIO"
tap_text "zzDOCSTUDIO" >/dev/null 2>&1; settle 6
shot drawer_document; listing drawer_document 70
verdict look-chip "Clean dark"
verdict look-five "Typewriter"
verdict background "Page background"
verdict heading-look "Heading look"
verdict vis-back "Background look"
verdict vis-none "None"
verdict scroll-row "Scroll"
verdict zoom-row "Zoom"
verdict aspect-row "Aspect"

# Outline: the headings, then a tap keys Scroll there
if drawer_tab "Outline"; then
    # the headings arrive after the page is read; a slow emulator (VisLab stills drawing on its software GPU) takes a while
    # and a busy app can drop the tab press itself (run 48747866854 stayed on Look): press it again between waits
    for i in 1 2 3 4 5 6 7 8; do has "Part 3" && break; sleep 3; [ $((i % 2)) -eq 0 ] && drawer_tab "Outline" >/dev/null; done
    shot drawer_outline; listing drawer_outline 60
    verdict outline-heading "Part 3"
    tap_text "Part 3" >/dev/null 2>&1; settle 3
    shot outline_jumped
    sleep 6   # the autosave
    adb shell "run-as com.fadcam.beta sh -c 'cat files/faditor/projects/*/project.json'" > /tmp/proj.json 2>/dev/null
    echo "project files read: $(wc -c < /tmp/proj.json) bytes"
    if grep -q '"doc"' /tmp/proj.json && grep -q '"progress"' /tmp/proj.json; then
        echo "VERDICT PASS outline-key: the project saves the document with a Scroll key"
    else
        echo "VERDICT LOOK outline-key: no saved Scroll key found yet (outline_jumped.png)"
        grep -o '"doc":{[^}]*' /tmp/proj.json | head -3
    fi
else
    echo "VERDICT FAIL outline-tab: no Outline tab"
fi
key 4; settle 3
shot preview_with_document

# the parity probe: preview view against export drawing
adb logcat -c
adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.faditor.doc.DocStudioProbe -e rel zzDOCSTUDIO.md >/dev/null
for i in $(seq 1 60); do sleep 2; adb logcat -d | grep -q "PROBE docstudio done\|PROBE docstudio failed" && break; done
adb logcat -d | grep "PROBE docstudio" | tee /tmp/probe.txt
grep -q "PROBE docstudio done" /tmp/probe.txt || echo "VERDICT FAIL probe: did not finish"
if grep -q "CHECK.*FAIL" /tmp/probe.txt; then echo "VERDICT FAIL probe: a check failed"; else grep -q "CHECK" /tmp/probe.txt && echo "VERDICT PASS probe: every parity check passed"; fi
mkdir -p "$OUT/probe"
for t in 0 2500 5000; do
  for k in preview export; do adb exec-out run-as com.fadcam.beta cat "files/doc/studio-$k-$t.png" > "$OUT/probe/studio-$k-$t.png" 2>/dev/null; done
done
if adb logcat -d -b crash | grep -q "com.fadcam"; then echo "VERDICT FAIL crash: the app crashed"; adb logcat -d -b crash | tail -40; else echo "VERDICT PASS crash: no crash"; fi
