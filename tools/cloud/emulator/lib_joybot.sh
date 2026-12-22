# Joybot on an emulator with a pretend AI service (sourced after lib.sh): no key, no real model. See pretend_ai.py.
. "$HERE_LIB/lib_app.sh"
R="$OUT/result.txt"
res() { echo "$1" | tee -a "$R"; }
SRV=""
stop_srv() { [ -n "$SRV" ] && kill "$SRV" 2>/dev/null; SRV=""; }
trap stop_srv EXIT
serve() {   # serve <name>: the turns come on stdin
    [ -n "$SRV" ] && { kill "$SRV" 2>/dev/null; wait "$SRV" 2>/dev/null; }; SRV=""   # gone before the next one listens
    PORT=$((${PORT:-18080} + 1))   # each case its own port here: an old service must never answer the next question
    W="$OUT/$1"; mkdir -p "$W"; cat > "$W/turns.json"
    python3 "$HERE_LIB/pretend_ai.py" "$PORT" "$W/turns.json" "$W" > "$W/service.txt" 2>&1 & SRV=$!
    local i; for i in $(seq 1 50); do (exec 3<>"/dev/tcp/127.0.0.1/$PORT") 2>/dev/null && break; sleep 0.2; done   # listening
    adb reverse tcp:18080 "tcp:$PORT" >/dev/null
}
wait_file() { local i; for i in $(seq 1 "$2"); do [ -e "$1" ] && return 0; sleep 1; done; return 1; }
# The screen in front, asked of the system: a screen dump can fail while Joybot is moving and then shows the one before.
in_front() { adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -q "$1"; }
LOCAL_AI=http://127.0.0.1:18080/v1
# point_at <url>: his settings, written with the app stopped (a server of your own needs a model picked too)
point_at() {
    adb shell am force-stop "$PKG"; settle 2
    adb shell "run-as $PKG cat shared_prefs/app_prefs.xml" > /tmp/prefs.xml 2>/dev/null
    python3 - "$1" <<'PY'
import os, sys, xml.etree.ElementTree as ET
p = "/tmp/prefs.xml"
root = ET.parse(p).getroot() if os.path.getsize(p) else ET.Element("map")
for e in list(root):
    if e.get("name") in ("ai_base_url", "ai_model"): root.remove(e)
for k, v in (("ai_base_url", sys.argv[1]), ("ai_model", "pretend/model")):
    e = ET.SubElement(root, "string", name=k); e.text = v
ET.ElementTree(root).write(p, encoding="utf-8", xml_declaration=True)
PY
    adb push /tmp/prefs.xml /data/local/tmp/app_prefs.xml >/dev/null
    adb shell "run-as $PKG mkdir -p shared_prefs && run-as $PKG cp /data/local/tmp/app_prefs.xml shared_prefs/app_prefs.xml"
}
ndone() { adb logcat -d -s JoybotDone:I 2>/dev/null | grep -ac "| reply "; }
# ask <words> [room] [more am extras]: a fresh chat with these words sent
ask() {
    local w="$1" room="${2:-LOBBY}"; shift; [ $# -gt 0 ] && shift
    adb logcat -c; settle 1; DONE0=$(ndone)   # clearing the log can fail: only a reply newer than this one counts
    adb shell "am start -n $PKG/com.fadcam.ui.RoomDoorActivity -e room joybot-chat --es chat_room $room $* --es ask '$w'" >/dev/null
}
# said <seconds>: his finished reply (tag JoybotDone); when nothing finished, the last thing he said (and returns 1)
said() {
    local i t
    for i in $(seq 1 "$1"); do
        [ "$(ndone)" -gt "${DONE0:-0}" ] || { sleep 1; continue; }
        t=$(adb logcat -d -s JoybotDone:I 2>/dev/null | grep -a "| reply " | tail -1 | sed 's/.*| reply //' | tr -d '\r')
        [ -n "$t" ] && { echo "$t"; return 0; }
        sleep 1
    done
    adb logcat -d -s JoybotSay:I 2>/dev/null | grep -a "JoybotSay" | tail -1 | sed 's/.*JoybotSay[^:]*: //' | tr -d '\r'
    return 1
}
# vdump: the app's own view dump into /tmp/ui.xml (uiautomator's never comes back while Joybot moves); the old way if refused
vdump() {
    adb shell am broadcast -n "$PKG/com.fadcam.debug.ViewTreeDumpReceiver" --es out v.xml >/dev/null 2>&1
    adb exec-out run-as "$PKG" cat files/viewtree/v.xml > /tmp/v.xml 2>/dev/null
    if grep -q "<node" /tmp/v.xml; then cp /tmp/v.xml /tmp/ui.xml; else echo "vdump: refused, using uiautomator"; dump; fi
}
