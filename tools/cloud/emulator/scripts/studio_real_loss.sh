# Nothing may go from a project without a word: a save that was cut off or stopped half way, and media another app deleted
# (a film on a layer, a picture, a main clip and a film on a layer together). Emulator only; every project is made up.
. "$HERE_LIB/lib_edge_studio.sh"
says() { python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -qi "$1"; }
D() { echo "files/faditor/projects/$1"; }
# not open_studio: it presses "Got it", and the notices looked for here have that button
open_it() {
    adb shell am force-stop $PKG; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio -e project_id "$1" >/dev/null; settle 22
}
# press Export now until its sheet has gone (a busy tablet shows it a while after the dump)
start_export() {   # <name>
    local i; tap_text btn_export >/dev/null 2>&1; settle 6; shot "$1_export_sheet"
    for i in 1 2 3 4 5 6 7 8; do tap_text "Export now" >/dev/null 2>&1; settle 4; rm -f /tmp/ui.xml; dump >/dev/null; says "missing\|repaired\|=Done" && break; done
    see "$1_export_going"
}
shut() { adb shell am force-stop $PKG; settle 1; }
name_is() { adb shell "run-as $PKG cat $(D "$1")/project.json" | grep -o '"name": *"[^"]*"' | head -1; }

through_intro; settle 2
vid film 640x360 8
vid pip 320x180 8

echo "######## a save cut off in the middle"
proj TEST-cutoff '{"clips":[c("film",8000)]}'
adb shell "run-as $PKG cp $(D TEST-cutoff)/project.json $(D TEST-cutoff)/project.json.bak"
adb shell "run-as $PKG sh -c 'head -c 300 $(D TEST-cutoff)/project.json.bak > $(D TEST-cutoff)/project.json'"
open_it TEST-cutoff; see cutoff
in_studio && say "PASS a cut-off save: the project still opens" || say "FAIL a cut-off save: the project does not open"
says "save before it" && say "PASS a cut-off save: it says which save this is" || say "FAIL a cut-off save: an older save opened without a word"
tap_text "Got it" >/dev/null 2>&1; settle 2; shot cutoff_after; calm cutoff

echo "######## the app stopped between the two renames of a save"
proj TEST-between '{"clips":[c("film",8000)]}'
adb shell "run-as $PKG sh -c 'cd $(D TEST-between) && cp project.json project.json.bak && sed s/TEST\ between/TEST\ newest/ project.json > project.json.tmp && rm project.json'"
adb shell "run-as $PKG ls -l $(D TEST-between)"
open_it TEST-between; see between
if says "TEST newest"; then say "PASS stopped half way: the newest save opens"; else say "FAIL stopped half way: not the newest save"; fi
says "save before it" && say "FAIL stopped half way: a warning although nothing is missing" || say "PASS stopped half way: no needless warning"
calm between

echo "######## neither save can be read"
proj TEST-dead '{"clips":[c("film",8000)]}'
adb shell "run-as $PKG sh -c 'cd $(D TEST-dead) && head -c 200 project.json > x && cp x project.json.bak && mv x project.json'"
open_it TEST-dead; see dead; echo "front: $(front)"; settle 3; see dead_later
says "can.t be opened" && say "PASS neither save can be read: it says so" || say "FAIL neither save can be read: it closed without saying so"
adb shell "run-as $PKG ls -lR $(D TEST-dead)"; calm dead

echo "######## the first film is there but empty (a copy that never finished)"
proj TEST-empty '{"clips":[c("film",3000),c("pip",5000,1)]}'
adb shell "run-as $PKG sh -c ': > $(D TEST-empty)/film.mp4'"
open_it TEST-empty; settle 5; see empty; says "Opening project" && say "FAIL an empty film: the project never opens" || say "PASS an empty film: the project opens"
calm empty

echo "######## a film on a layer is gone"
PIP='{"id":"TEST-pip","sourceUri":"project://%s.mp4","inPointMs":0,"outPointMs":6000,"sourceDurationMs":8000,"layerId":"video-a","overlayStartMs":0,"displayName":"holiday.mp4"}'
gone() { adb shell "run-as $PKG rm $(D "$1")/$2.mp4"; }
proj TEST-pip "{'clips':[c('film',8000)],'overlayClips':[dict(id='TEST-pip',sourceUri='project://pip.mp4',inPointMs=0,outPointMs=6000,sourceDurationMs=8000,layerId='video-a',overlayStartMs=0,displayName='holiday.mp4')]}"
gone TEST-pip pip
open_it TEST-pip; see pip_open
says "missing" && say "PASS a layer's film is gone: told at opening" || say "FAIL a layer's film is gone: not told at opening"
says "holiday" && say "PASS a layer's film is gone: it is named" || say "FAIL a layer's film is gone: not named"
key 4; settle 2; dump >/dev/null; tap_text "=OK" >/dev/null 2>&1; settle 2
start_export pip
says "missing\|repaired" && say "PASS a layer's film is gone: Export stops and says so" || say "FAIL a layer's film is gone: Export went on without it"
calm pip

echo "######## a main clip AND a film on a layer are gone"
proj TEST-both "{'clips':[c('film',8000),c('wide',4000,1)],'overlayClips':[dict(id='TEST-pip',sourceUri='project://pip.mp4',inPointMs=0,outPointMs=6000,sourceDurationMs=8000,layerId='video-a',overlayStartMs=0,displayName='holiday.mp4')]}"
gone TEST-both pip
open_it TEST-both; see both_open
says "holiday" && say "PASS both gone: the layer's film is in the list too" || say "FAIL both gone: the layer's film is not mentioned"
calm both

echo "######## a picture is gone"
proj TEST-pic "{'clips':[c('film',8000)],'textOverlays':[dict(t(1,'',0.5,endMs=8000),imageUri='project://assets/logo.png',name='Our logo')]}"
open_it TEST-pic; see pic_open
says "missing\|repaired" && say "PASS a picture is gone: told at opening" || say "FAIL a picture is gone: not told at opening"
key 4; settle 2; dump >/dev/null; tap_text "=OK" >/dev/null 2>&1; settle 2
start_export pic
says "missing\|repaired" && say "PASS a picture is gone: Export stops and says so" || say "FAIL a picture is gone: Export went on without it"
calm pic; shut
cat "$RES"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
