# limit: 2200
# P122: a card from a Wikipedia article in Studio, from recorded answers (tools/jvm-harness/fixtures/wiki, see its README): the
# debug build's WikiStandIn reads them from the app's own files. The emulator's internet is off from the start, so nothing
# here can reach the real Wikipedia. The "article's picture" is a test pattern made here. Run it on "both".
. "$HERE_LIB/lib_edge_studio.sh"
FX=tools/jvm-harness/fixtures/wiki
REC=files/wiki_recorded
FULL="credit picture points title"
H=$(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+'); W=${H%x*}; H=${H#*x}
[ "$(adb shell dumpsys window displays | grep -m1 -oE 'cur=[0-9]+x' | grep -oE '[0-9]+')" = "$H" ] && { t=$W; W=$H; H=$t; }   # turned
echo "screen $W x $H"
# Every window of the app through the debug hook: Joybot and the film never hold still, so uiautomator often read nothing here.
dump() {
    rm -f /tmp/ui.xml
    adb shell am broadcast -n "$PKG/com.fadcam.debug.ViewTreeDumpReceiver" --es out wiki.xml --ez all true >/dev/null 2>&1
    adb exec-out run-as "$PKG" cat files/viewtree/wiki.xml > /tmp/ui.xml 2>/dev/null
}
in_dump() { python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
at() {   # <needle>: the last one drawn (the window in front comes last)
    python3 - /tmp/ui.xml "$HERE_LIB" "$1" <<'PY'
import sys
sys.path.insert(0, sys.argv[2]); import uia
m = [n for n in uia.match(uia.nodes(sys.argv[1]), sys.argv[3]) if n["b"][2] > n["b"][0] and n["b"][3] > n["b"][1]]
if m: print(m[-1]["cx"], m[-1]["cy"])
PY
}
press() {   # <needle>: wait until it is there and still, bring it onto the screen (the tool bar is always at the foot), tap it once
    local i a b=""
    for i in $(seq 1 14); do
        dump; a=$(at "$1")
        if [ -n "$a" ] && [ "${a#* }" -gt $((H - 30)) ] && [ "${1#tool_}" = "$1" ]; then adb shell input swipe $((W / 2)) $((H * 8 / 10)) $((W / 2)) $((H * 5 / 10)) 500; b=""; sleep 1; continue; fi
        [ -n "$a" ] && [ "$a" = "$b" ] && { echo "press '$1' at $a"; tap $a; sleep 1; return 0; }
        b="$a"; sleep 1
    done
    say "FAIL walk: never found '$1'"; shot "lost_$(echo "$1" | tr -c 'A-Za-z0-9' _)"; return 1
}
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; shot "FAIL_$(echo "${1%%:*}" | tr -c 'A-Za-z0-9' _)"; fi; }
shows() { local i r=0; for i in $(seq 1 12); do dump; in_dump "$2" && { r=1; break; }; sleep 1; done; yes_no "$1" $r; }
gone() { local i r=0; for i in $(seq 1 12); do dump; in_dump btn_undo && ! in_dump "$2" && { r=1; break; }; sleep 1; done; yes_no "$1" $r; }
rec() {   # <file> <name>: one recorded answer into the app
    adb push "$1" /data/local/tmp/wiki_rec >/dev/null; adb shell chmod 644 /data/local/tmp/wiki_rec
    adb shell "run-as $PKG mkdir -p $REC && run-as $PKG cp /data/local/tmp/wiki_rec '$REC/$2'"
}
flag() { adb shell "run-as $PKG touch $REC/$1"; }
unflag() { adb shell "run-as $PKG rm -f $REC/$1"; }
sheet() { press tool_add_asset; sleep 1; [ -n "${1:-}" ] && shot "$1"; press "=Wikipedia card"; }
ask() {   # <words>: into the field beside the Search button, letter by letter: all at once, the keyboard dropped some
    local i a; dump; a=$(at "=Search"); tap $((W / 3)) "${a#* }"; settle 3
    for i in $(echo "$1" | grep -o .); do adb shell input text "$i"; done; settle 1
    dump; in_dump "=$1" && say "PASS typed: $1" || say "FAIL typed: $1 is not what the field shows"
    press "=Search"
}
parts() {   # <project>: the roles saved, sorted
    project_json "$1" | python3 -c "import sys,json; print(' '.join(sorted(o['wiki']['role'] for o in json.load(sys.stdin)['timeline'].get('textOverlays',[]) if 'wiki' in o)))"
}
saved() {   # <what> <project> <roles>: the editor saves a few seconds after a change
    local i p; for i in $(seq 1 20); do p=$(parts "$2"); [ "$p" = "$3" ] && break; sleep 2; done
    [ "$p" = "$3" ] && yes_no "$1" 1 || yes_no "$1 (saved: '$p')" 0
}
export_sheet() {   # <picture>: open and wait for it
    local i; press btn_export; for i in $(seq 1 12); do dump; in_dump "Export now" && break; sleep 1; done; sleep 1; dump; shot "$1"
}

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell svc wifi disable; adb shell svc data disable; settle 5
adb shell ping -c 1 -W 3 1.1.1.1 >/dev/null 2>&1 && say "FAIL the internet is still on" || say "PASS the internet is off for the whole walk"
vid wide 1280x720 6; vid tall 720x1280 6
ffmpeg -loglevel error -y -f lavfi -i "testsrc=size=1280x714" -frames:v 1 /tmp/wiki_pic.jpg

echo "######## 1: the real way in, with no internet"
proj TEST-wiki '{"clips":[c("wide",6000,0)]}'; adb logcat -c; C0=0; open_studio TEST-wiki
shot studio_before; sheet add_sheet
shows "sheet: says nothing is loaded until a search" "Nothing is loaded until you search"; shot sheet_start
grep -q "^FAIL sheet" "$RES" && { cat "$RES"; exit 1; }   # nothing more to learn without it
ask axolotl
shows "no internet: said plainly" "No internet"; shot no_internet
shows "no internet: can be tried again" "=Try again"

echo "######## 2: recorded answers"
rec $FX/search_en.json search.json; rec $FX/article_en.json article_Axolotl.json; rec $FX/article_mercury.json "article_Axolotl+%28disambiguation%29.json"
rec $FX/meanings_mercury.json meanings.json; rec $FX/picture_axolotl.json imageinfo.json; rec /tmp/wiki_pic.jpg picture
rec $FX/article_missing.json article_Xolotl.json; rec $FX/article_ar.json article.json
flag busy; press "=Try again"
shows "busy: said plainly" "asks for a short break"; shot busy; unflag busy
flag slow; press "=Try again"
shows "slow: says it is still waiting" "Still waiting"; shot slow; press "=Stop"
shows "slow: can be stopped" "Nothing is loaded until you search"; unflag slow
press "=Search"
shows "search: lists articles with their line" "Species of salamander"; shot results
shows "search: marks a word of several meanings" "Several meanings"
press "Aztec god of fire"
shows "missing article: said plainly" "has no article for that"; shot missing
press "=Search"; press "Axolotl (disambiguation)"
shows "several meanings: a list to pick from" "Mercury (planet)"; shot meanings
press "=Search"; press "Species of salamander"
gone "card: the sheet is gone, Studio is in front" "=Search"; settle 3; shot card_in_film
saved "card: saved with title, points, picture and credit" TEST-wiki "$FULL"

echo "######## 3: one Undo, one Redo"
press btn_undo; saved "undo: one step takes the whole card away" TEST-wiki ""; shot undone
press btn_redo; saved "redo: and one brings it back" TEST-wiki "$FULL"; shot redone

echo "######## 4: closed, opened again"
key 3; settle 4; open_studio TEST-wiki; settle 3; shot reopened
project_json TEST-wiki > "$OUT/project_with_card.json"
python3 - "$OUT/project_with_card.json" <<'PY' && r=1 || r=0
import json, sys
p = json.load(open(sys.argv[1])); t = p["timeline"]["textOverlays"]
credit = [o for o in t if o.get("wiki", {}).get("role") == "credit"][0]["text"]; print(credit)
pic = [o for o in t if o.get("wiki", {}).get("role") == "picture"][0]; print(pic["imageUri"], p["schemaVersion"])
sys.exit(0 if all(w in credit for w in ("Axolotl", "Wikipedia contributors", "oldid=1392282753", "CC BY-SA 4.0", "LoKiLeCh", "CC BY-SA 3.0"))
         and pic["imageUri"].startswith("project://assets/") and p["schemaVersion"] == 18 else 1)
PY
yes_no "reopened: the credit names article, authors, licence, picture's author and licence; picture in the project; stamp 18" $r
export_sheet export_sheet_credited
in_dump "Export now" && ! in_dump "no longer shows its full credit" && r=1 || r=0; yes_no "export sheet: silent while the credit is there" $r
key 4; settle 2

echo "######## 5: the credit taken off"
# As a person would: tap the credit on the timeline, then Delete. What that takes away is told, not judged.
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml; a=$(at "Credit. Starts at")
if [ -n "$a" ]; then
    tap $a; settle 2; shot credit_picked; press tool_delete; settle 8; say "NOTE Delete with the credit picked leaves: '$(parts TEST-wiki)'"; shot credit_deleted
    dump; in_dump "=Cancel" && shot delete_asks
else say "NOTE the credit was not named on the timeline"; fi
adb shell am force-stop "$PKG"; settle 2
python3 -c "
import json
p = json.load(open('$OUT/project_with_card.json')); t = p['timeline']; gone = [o['id'] for o in t['textOverlays'] if o.get('wiki', {}).get('role') == 'credit']
t['textOverlays'] = [o for o in t['textOverlays'] if o['id'] not in gone]
json.dump(p, open('/tmp/nocredit.json', 'w'), ensure_ascii=False); print('removed', len(gone))"
adb push /tmp/nocredit.json /data/local/tmp/nocredit.json >/dev/null; adb shell chmod 644 /data/local/tmp/nocredit.json
adb shell "run-as $PKG cp /data/local/tmp/nocredit.json files/faditor/projects/TEST-wiki/project.json"
open_studio TEST-wiki; settle 3; shot without_credit
export_sheet export_sheet_missing
in_dump "no longer shows its full credit" && r=1 || r=0; yes_no "export sheet: one quiet line when the credit is gone" $r
in_dump "Export now" && r=1 || r=0; yes_no "export sheet: the export is not blocked" $r
press "=Put it back"; settle 1; dump; shot export_sheet_put_back
in_dump "Export now" && ! in_dump "no longer shows its full credit" && r=1 || r=0; yes_no "put back: the line is gone" $r
key 4; settle 3; shot credit_back
saved "put back: the credit is in the film again" TEST-wiki "$FULL"

echo "######## 6: a tall film, Japanese, no picture that may be reused"
rec $FX/article_ja.json article.json; rec $FX/picture_local.json imageinfo.json
proj TEST-wiki-ja '{"clips":[c("tall",6000,0)]}'; open_studio TEST-wiki-ja; sheet; press "=English"; settle 1; shot languages; press "=日本語"
ask fuji; press "Body of water in Mexico"; shot no_picture_toast
gone "Japanese: the card is made" "=Search"; settle 3; shot card_japanese
saved "no reusable picture: the card is made without one" TEST-wiki-ja "credit points title"

echo "######## 7: right to left"
rec $FX/article_ar.json article.json; rec $FX/picture_axolotl.json imageinfo.json
proj TEST-wiki-ar '{"clips":[c("wide",6000,0)]}'; open_studio TEST-wiki-ar; sheet; press "=日本語"; press "=العربية"
ask qahwa; press "Body of water in Mexico"
gone "Arabic: the card is made" "=Search"; settle 3; shot card_arabic
saved "Arabic: saved whole" TEST-wiki-ar "$FULL"
calm "the walk"

echo "######## 8: the exported films, internet still off"
# Film and card are cut to 1.5 s in the saved file first: this emulator draws films very slowly, and exporting only a part needs
# ffmpeg-kit, which has no x86_64 build.
short() {
    project_json "$1" | python3 -c "
import json, sys
p = json.load(sys.stdin); t = p['timeline']; t['clips'] = t['clips'][:1]; t['clips'][0]['outPointMs'] = 1500
for o in t['textOverlays']: o['startMs'], o['endMs'] = 0, 1500
json.dump(p, open('/tmp/short.json', 'w'), ensure_ascii=False)"
    adb push /tmp/short.json /data/local/tmp/short.json >/dev/null; adb shell chmod 644 /data/local/tmp/short.json
    adb shell "run-as $PKG cp /data/local/tmp/short.json files/faditor/projects/$1/project.json"
}
export_film() {   # <project>: from the saved project, as the Export button does
    local i end="" name t0; t0=$(date +%s)
    adb shell am force-stop "$PKG"; settle 2; short "$1"; adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.export.ExportDebugActivity" -e project_id "$1" --ez keep_awake true >/dev/null
    for i in $(seq 1 100); do end=$(adb logcat -d -s ExportService:* | grep -m1 -E "Export completed|Export failed|Export cancelled"); [ -n "$end" ] && break; sleep 4; done
    adb logcat -d > "$OUT/$1_export_log.txt"
    name=$(grep -m1 -oE "Exported into the Joy Creator folder: .*" "$OUT/$1_export_log.txt" | sed -E 's/^Exported into the Joy Creator folder: //' | tr -d '\r')
    echo "$1: $end [$name] $(( $(date +%s) - t0 )) s"
    if [ -n "$name" ] && adb pull "/sdcard/Documents/JoyCreatorTest/$name" "$OUT/$1.mp4" >/dev/null 2>&1; then
        ffmpeg -loglevel error -y -ss 1 -i "$OUT/$1.mp4" -frames:v 1 "$OUT/film_$1.png"
        say "PASS $1: exported with the internet off (look at film_$1.png)"
    else say "FAIL $1: no exported film ($end)"; fi
}
export_film TEST-wiki; export_film TEST-wiki-ar; export_film TEST-wiki-ja
cat "$RES"
echo "script done"
! grep -qE "^(FAIL|FAULT)" "$RES"
