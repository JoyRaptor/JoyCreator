# Helpers for the owed-check walks (sourced after lib.sh). The editor, the Library and Joybot never go idle, so
# uiautomator cannot read them; the debug build's view-tree hook can. Dialogs are separate windows the hook does not
# see, so uiautomator is still tried first.
. "$HERE_LIB/lib_app.sh"

hdump() {   # the front screen's views through the debug hook, into /tmp/ui.xml
    adb shell am broadcast -n "$PKG/com.fadcam.debug.ViewTreeDumpReceiver" --es out owed.xml >/dev/null 2>&1
    sleep 1
    adb exec-out run-as "$PKG" cat files/viewtree/owed.xml > /tmp/ui.xml 2>/dev/null
}
dump() {
    rm -f /tmp/ui.xml
    adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
    ADB_TIMEOUT=25 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<node" /tmp/ui.xml 2>/dev/null || hdump
    [ -n "${1:-}" ] && cp /tmp/ui.xml "$OUT/ui_$1.xml"
}
has() { dump >/dev/null; python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$'; }
# has_fresh <needle> [tries]: read until the needle shows; a read that failed (something moves) does not count as an answer
has_fresh() {
    local i; for i in $(seq 1 "${2:-8}"); do
        adb shell rm -f /sdcard/ui.xml; rm -f /tmp/ui.xml; dump
        [ -s /tmp/ui.xml ] && python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "$1" | grep -qv '^0$' && return 0
        sleep 1
    done; return 1
}
listing() { dump "$1"; echo "--- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -"${2:-60}"; }
pass() { echo "VERDICT PASS $*"; }
fail() { echo "VERDICT FAIL $*"; }
bounds() { dump >/dev/null; python3 "$HERE_LIB/uia.py" find /tmp/ui.xml "$1" | head -1 | sed -n 's/.*(\([0-9]*\), \([0-9]*\), \([0-9]*\), \([0-9]*\)).*/\1 \2 \3 \4/p'; }

# seed_project <id> <name> <timeline-json>: a Studio project written straight into the app's files
seed_project() {
    cat > /tmp/seed.json <<JSON
{"schemaVersion":7,"id":"$1","name":"$2","createdAt":1796689329454,"lastModified":1796689706543,"timeline":$3,
"canvasPreset":"original","exportSettings":{"resolution":"ORIGINAL","quality":"HIGH","format":"MP4","cleanAudio":false}}
JSON
    adb push /tmp/seed.json "/data/local/tmp/$1.json" >/dev/null
    adb shell "run-as $PKG mkdir -p files/faditor/projects/$1 && run-as $PKG cp /data/local/tmp/$1.json files/faditor/projects/$1/project.json"
}
project_json() { adb exec-out run-as "$PKG" cat "files/faditor/projects/$1/project.json" 2>/dev/null; }
open_studio() {   # <project id>
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room studio -e project_id "$1" >/dev/null
    settle 15
    tap_text "=Got it" >/dev/null 2>&1; settle 1
}
open_room() {   # <room>
    adb shell am force-stop "$PKG"; settle 2
    adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room "$1" >/dev/null
    settle 10
}
three_titles='{"clips":[],"rippleMode":"ripple","textOverlays":[
{"id":"TEST-t1","text":"ONE","colorInt":-1,"centerX":0.5,"centerY":0.2,"sizeFraction":0.1,"startMs":0,"endMs":5000},
{"id":"TEST-t2","text":"TWO","colorInt":-1,"centerX":0.5,"centerY":0.45,"sizeFraction":0.1,"startMs":0,"endMs":5000},
{"id":"TEST-t3","text":"THREE","colorInt":-1,"centerX":0.5,"centerY":0.7,"sizeFraction":0.1,"startMs":0,"endMs":5000}]}'
