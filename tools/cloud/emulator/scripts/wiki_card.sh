# P122: a card from a Wikipedia article in Studio, from recorded answers (tools/jvm-harness/fixtures/wiki, see its README): the
# debug build's WikiStandIn reads them from the app's own files. The emulator's internet is off from the start, so nothing
# here can reach the real Wikipedia. The "article's picture" is a test pattern made here. Run it on "both".
. "$HERE_LIB/lib_edge_studio.sh"
FX=tools/jvm-harness/fixtures/wiki
REC=files/wiki_recorded
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; shot "FAIL_${1%% *}"; fi; }
shows() { local i r=0; for i in 1 2 3 4 5; do has "$2" && { r=1; break; }; sleep 2; done; yes_no "$1" $r; }
rec() {   # <file> <name>: one recorded answer into the app
    adb push "$1" /data/local/tmp/wiki_rec >/dev/null; adb shell chmod 644 /data/local/tmp/wiki_rec
    adb shell "run-as $PKG mkdir -p $REC && run-as $PKG cp /data/local/tmp/wiki_rec '$REC/$2'"
}
flag() { adb shell "run-as $PKG touch $REC/$1"; }
unflag() { adb shell "run-as $PKG rm -f $REC/$1"; }
sheet() {   # Add > Wikipedia card
    tap_text tool_add_asset >/dev/null 2>&1 || tap_text "=Add" >/dev/null 2>&1; settle 3
    has "Wikipedia card" || { adb shell input swipe 500 1500 500 900 300; settle 2; }
    [ -n "${1:-}" ] && shot "$1"
    tap_text "Wikipedia card" >/dev/null 2>&1; settle 3
}
ask() { tap_text "=Search Wikipedia" >/dev/null 2>&1; settle 1; adb shell input text "$1"; settle 1; tap_text "=Search" >/dev/null 2>&1; settle 3; }
parts() {   # <project>: the roles saved, sorted
    project_json "$1" | python3 -c "import sys,json; print(' '.join(sorted(o['wiki']['role'] for o in json.load(sys.stdin)['timeline'].get('textOverlays',[]) if 'wiki' in o)))"
}
got_it() { local i; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done; }

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell svc wifi disable; adb shell svc data disable; settle 5
adb shell ping -c 1 -W 3 1.1.1.1 >/dev/null 2>&1 && say "FAIL the internet is still on" || say "PASS the internet is off for the whole walk"
vid wide 1280x720 12; vid tall 720x1280 12
ffmpeg -loglevel error -y -f lavfi -i "testsrc=size=1280x714" -frames:v 1 /tmp/wiki_pic.jpg

echo "######## 1: the real way in, with no internet"
proj TEST-wiki '{"clips":[c("wide",12000,0)]}'; adb logcat -c; C0=0; open_studio TEST-wiki; got_it
see studio_before; sheet add_sheet; see sheet_start
shows "sheet: says nothing is loaded until a search" "Nothing is loaded until you search"
ask axolotl; settle 3; see no_internet
shows "no internet: said plainly" "No internet"
shows "no internet: can be tried again" "Try again"

echo "######## 2: recorded answers"
rec $FX/search_en.json search.json; rec $FX/article_en.json article_Axolotl.json; rec $FX/article_mercury.json "article_Axolotl+%28disambiguation%29.json"
rec $FX/meanings_mercury.json meanings.json; rec $FX/picture_axolotl.json imageinfo.json; rec /tmp/wiki_pic.jpg picture
rec $FX/article_missing.json article_Xolotl.json; rec $FX/article_ar.json article.json
adb shell "run-as $PKG ls -l $REC"
flag busy; tap_text "=Try again" >/dev/null 2>&1; settle 3; see busy
shows "busy: said plainly" "asks for a short break"; unflag busy
flag slow; tap_text "=Try again" >/dev/null 2>&1; settle 8; see slow
shows "slow: says it is still waiting" "Still waiting"; tap_text "=Stop" >/dev/null 2>&1; settle 2
shows "slow: can be stopped" "Nothing is loaded until you search"; unflag slow
tap_text "=Search" >/dev/null 2>&1; settle 4; see results
shows "search: lists articles with their line" "Species of salamander"
shows "search: marks a word of several meanings" "Several meanings"
tap_text "Aztec god of fire" >/dev/null 2>&1; settle 3; see missing
shows "missing article: said plainly" "has no article for that"
tap_text "=Search" >/dev/null 2>&1; settle 4; tap_text "Axolotl (disambiguation)" >/dev/null 2>&1; settle 4; see meanings
shows "several meanings: a list to pick from" "Mercury (planet)"
tap_text "=Search" >/dev/null 2>&1; settle 4; tap_text "Species of salamander" >/dev/null 2>&1; settle 7; see card_in_film
if in_studio && ! has "Search Wikipedia"; then r=1; else r=0; fi; yes_no "card: the sheet is gone, Studio is in front" $r
settle 5; [ "$(parts TEST-wiki)" = "credit picture points title" ] && r=1 || r=0; yes_no "card: saved with title, points, picture and credit ($(parts TEST-wiki))" $r

echo "######## 3: one Undo, one Redo"
tap_text btn_undo >/dev/null 2>&1; settle 7; shot undone
[ -z "$(parts TEST-wiki)" ] && r=1 || r=0; yes_no "undo: one step takes the whole card away ($(parts TEST-wiki))" $r
tap_text btn_redo >/dev/null 2>&1; settle 7; shot redone
[ "$(parts TEST-wiki)" = "credit picture points title" ] && r=1 || r=0; yes_no "redo: and one brings it back" $r

echo "######## 4: closed, opened again"
key 3; settle 4; adb shell am force-stop "$PKG"; settle 2; open_studio TEST-wiki; got_it; settle 4; see reopened
project_json TEST-wiki > "$OUT/project_with_card.json"
python3 - "$OUT/project_with_card.json" <<'PY' && r=1 || r=0
import json, sys
p = json.load(open(sys.argv[1])); t = p["timeline"]["textOverlays"]
credit = [o for o in t if o.get("wiki", {}).get("role") == "credit"][0]["text"]; print(credit)
pic = [o for o in t if o.get("wiki", {}).get("role") == "picture"][0]; print(pic["imageUri"], p["schemaVersion"])
sys.exit(0 if all(w in credit for w in ("Axolotl", "Wikipedia contributors", "oldid=1392282753", "CC BY-SA 4.0", "LoKiLeCh", "CC BY-SA 3.0"))
         and pic["imageUri"].startswith("project://assets/") else 1)
PY
yes_no "reopened: the credit names article, authors, licence, picture's author and licence; the picture is in the project" $r
tap_text btn_export >/dev/null 2>&1; settle 4; see export_sheet_credited
if has "Export now" && ! has "no longer shows its full credit"; then r=1; else r=0; fi; yes_no "export sheet: silent while the credit is there" $r
key 4; settle 2

echo "######## 5: the credit taken off (in the saved file: the objects on the timeline are drawn, not named, for a script)"
adb shell am force-stop "$PKG"; settle 2
project_json TEST-wiki | python3 -c "
import sys, json
p = json.load(sys.stdin); t = p['timeline']; gone = [o['id'] for o in t['textOverlays'] if o.get('wiki', {}).get('role') == 'credit']
t['textOverlays'] = [o for o in t['textOverlays'] if o['id'] not in gone]
json.dump(p, open('/tmp/nocredit.json', 'w'), ensure_ascii=False); print('removed', len(gone))"
adb push /tmp/nocredit.json /data/local/tmp/nocredit.json >/dev/null; adb shell chmod 644 /data/local/tmp/nocredit.json
adb shell "run-as $PKG cp /data/local/tmp/nocredit.json files/faditor/projects/TEST-wiki/project.json"
open_studio TEST-wiki; got_it; settle 3; see without_credit
tap_text btn_export >/dev/null 2>&1; settle 4; see export_sheet_missing
shows "export sheet: one quiet line when the credit is gone" "no longer shows its full credit"
has "Export now" && r=1 || r=0; yes_no "export sheet: the export is not blocked" $r
tap_text "=Put it back" >/dev/null 2>&1; settle 3; see export_sheet_put_back
if has "Export now" && ! has "no longer shows its full credit"; then r=1; else r=0; fi; yes_no "put back: the line is gone" $r
key 4; settle 6; see credit_back
[ "$(parts TEST-wiki)" = "credit picture points title" ] && r=1 || r=0; yes_no "put back: the credit is in the film again ($(parts TEST-wiki))" $r

echo "######## 6: the exported film, internet still off"
export_film() {   # <project>: from the saved project, as the Export button does
    local i end="" name
    adb shell am force-stop "$PKG"; settle 2; adb logcat -c
    adb shell am start -n "$PKG/com.fadcam.ui.faditor.export.ExportDebugActivity" -e project_id "$1" --ez keep_awake true >/dev/null
    for i in $(seq 1 120); do end=$(adb logcat -d -s ExportService:* | grep -m1 -E "Export completed|Export failed|Export cancelled"); [ -n "$end" ] && break; sleep 4; done
    adb logcat -d > "$OUT/$1_export_log.txt"
    name=$(grep -m1 -oE "Exported into the Joy Creator folder: .*" "$OUT/$1_export_log.txt" | sed -E 's/^Exported into the Joy Creator folder: //' | tr -d '\r')
    echo "$1: $end [$name]"
    if [ -n "$name" ] && adb pull "/sdcard/Documents/JoyCreatorTest/$name" "$OUT/$1.mp4" >/dev/null 2>&1; then
        ffmpeg -loglevel error -y -ss 3 -i "$OUT/$1.mp4" -frames:v 1 "$OUT/film_$1.png"
        say "PASS $1: exported with the internet off (look at film_$1.png)"
    else say "FAIL $1: no exported film ($end)"; fi
}
export_film TEST-wiki

echo "######## 7: right to left, and a tall Japanese one without a reusable picture"
proj TEST-wiki-ar '{"clips":[c("wide",12000,0)]}'; open_studio TEST-wiki-ar; got_it; sheet; ask qahwa
tap_text "Body of water in Mexico" >/dev/null 2>&1; settle 7; see card_arabic
settle 5; export_film TEST-wiki-ar
rec $FX/article_ja.json article.json; rec $FX/picture_local.json imageinfo.json
proj TEST-wiki-ja '{"clips":[c("tall",12000,0)]}'; open_studio TEST-wiki-ja; got_it; sheet; ask fuji
tap_text "Body of water in Mexico" >/dev/null 2>&1; settle 2; shot no_picture_toast; settle 5; see card_japanese
settle 5; [ "$(parts TEST-wiki-ja)" = "credit points title" ] && r=1 || r=0; yes_no "no reusable picture: the card is made without one ($(parts TEST-wiki-ja))" $r
export_film TEST-wiki-ja
calm "the walk"
adb logcat -d | grep -iE "WikiCard|FATAL" | tail -40
cat "$RES"
echo "script done"
! grep -qE "^(FAIL|FAULT)" "$RES"
