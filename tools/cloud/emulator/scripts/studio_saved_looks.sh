# A saved look carries the title's text look and goes on in one Undo; the captions panel with nothing captioned says so;
# Media Catalog counts what is found (12-22).
. "$HERE_LIB/lib_edge_studio.sh"
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
media
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
LOOK=$(python3 -c "print({'key':'factory:chrome-84','name':'Chrome 84','light':'still','look':__import__('json').load(open('app/src/main/assets/textlab/looks/chrome-84.text.json',encoding='utf-8'))})")
[ -n "$LOOK" ] || { say "FAIL no look file to test with"; exit 1; }
proj TEST-worn "{'clips':[],'textOverlays':[t(1,'CHROME',0.45,textLook=$LOOK)]}"
proj TEST-plain "{'clips':[],'textOverlays':[t(1,'PLAIN',0.45)]}"
proj TEST-missing '{"clips":[c("wide",2000,0),c("gone",2000,1),c("tall",2000,2)]}'
W='"words":[{"t":"hello","s":0,"e":1500},{"t":"there","s":1500,"e":3900}]'
proj TEST-captioned "{\"clips\":[c(\"wide\",4000,0,**{\"captionsEnabled\":True,\"captionStyleId\":\"pop\",\"captionCenterX\":0.5,\"captionCenterY\":0.7,\"captionSizeFraction\":0.08,\"transcripts\":[{\"id\":\"TEST-tr\",\"label\":\"Test\",\"engine\":\"vosk\",$W}],\"activeTranscript\":0})]}"
proj TEST-uncaptioned '{"clips":[c("wide",4000)]}'
saved() { adb shell "run-as $PKG cat files/faditor/projects/$1/project.json" | grep -c '"textLook"'; }
fresh() { adb shell rm -f /sdcard/ui.xml; rm -f /tmp/ui.xml; has "$1"; }   # never an old reading of the screen
drawer() {   # the title's drawer from its block on the timeline (no keyboard, no blinking cursor), unfolded to Saved looks
    adb shell "input tap 741 1895 & sleep 0.12; input tap 741 1895"; settle 6
    for i in 1 2 3; do fresh "=Got it" || break; tap_text "=Got it" >/dev/null 2>&1; settle 2; done
    adb shell dumpsys input_method | grep -q "mInputShown=true" && { key 4; settle 2; }
    shot "$1_folded"
    fresh "Saved looks" || { adb shell input swipe 540 ${2:-440} 540 1500 500; settle 6; }   # pull MORE down; it sits lower once a look adds rows
    for i in 1 2 3 4 5; do fresh "Saved looks" && break; swipe 540 1200 540 700 500; settle 2; done
}
echo "######## saved looks"
open_studio TEST-worn; settle 10; see worn_open; drawer worn 650; see worn_drawer
tap_text "Save look" >/dev/null 2>&1; settle 3; adb shell input text qz; settle 4; shot worn_name
tap_text "=Keep" >/dev/null 2>&1 || { adb shell dumpsys input_method | grep -q "mInputShown=true" && tap 946 1416 || tap 946 1974; }; settle 8; see worn_saved
adb shell "run-as $PKG cat shared_prefs/studio_user_presets.xml" > "$OUT/presets.xml"
grep -q "chrome-84" "$OUT/presets.xml" && r=1 || r=0; yes_no "the saved look holds the title's text look" $r
calm "saving a look"
open_studio TEST-plain; see plain_open; drawer plain; see plain_drawer
tap_text "=qz" >/dev/null 2>&1 || tap_text "qz" >/dev/null 2>&1; settle 8; shot plain_dressed
tap 1033 38; settle 6; see plain_dressed_closed
[ "$(saved TEST-plain)" -ge 1 ] && r=1 || r=0; yes_no "the saved look puts the text look on another title" $r
tap_text btn_undo >/dev/null 2>&1; settle 8; see plain_undone
[ "$(saved TEST-plain)" = 0 ] && r=1 || r=0; yes_no "one Undo takes it all off again" $r
calm "putting a saved look on"
echo "######## captions panel"
panel() {
    open_studio $1; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done
    for i in 1 2 3 4 5; do has tool_captions_icon && break; swipe 918 2120 300 2120 300; settle 2; done
    tap_text tool_captions_icon >/dev/null 2>&1; settle 4; see $1_captions
}
panel TEST-uncaptioned
has "No captions here yet" && r=1 || r=0; yes_no "nothing captioned: the panel says how to start" $r
tap_text "=Fit" >/dev/null 2>&1; settle 3; see TEST-uncaptioned_fit
has "No captions here yet" && ! has "Truncate" && r=1 || r=0; yes_no "nothing captioned: the Fit tab says it too, with no controls" $r
panel TEST-captioned
has "No captions here yet" && r=0 || r=1; yes_no "a captioned clip still has its controls" $r
calm "captions panel"
echo "######## media catalog"
open_studio TEST-missing; key 4; settle 2; in_studio || open_studio TEST-missing
tap_text btn_export >/dev/null 2>&1; settle 3
for i in 1 2 3 4 5; do fresh "Export now" && break; settle 3; done
for i in 1 2 3; do fresh "Export now" || break; tap_text "Export now" >/dev/null 2>&1; settle 4; done
see catalog
has "2 of 3 found" && r=1 || r=0; yes_no "one of three missing: the catalog says 2 of 3 found" $r
calm "media catalog"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
