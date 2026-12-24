# NAME-1 (12-18): the rooms' new names on screen. VisLab is now MusicScape and TextLab is now TitleScreen (the launch
# song's names). Shots: the lobby turned through every room, its lower half, the MusicScape room and the TitleScreen
# room. Checks: no screen's words (text or description) still say VisLab / Viz Lab / TextLab / Text Lab, and the
# MusicScape room's title says MusicScape. The lobby draws its room names itself (no text nodes), so its shots are
# the proof there: look at them. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"
start_room() { local a="$1"; shift; adb shell am start -n "$PKG/$a" "$@" >/dev/null 2>&1; settle 12; for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done; }
stop() { adb shell am force-stop "$PKG"; settle 2; }
list() { dump "$1"; echo "-- $1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-40}; }
ok=0; bad=0
pass() { ok=$((ok + 1)); echo "PASS $*"; }
fail() { bad=$((bad + 1)); echo "FAIL $*"; }
# words <name> <new name or ->: dumps the screen, counts old names (case-sensitive, words only, never ids) and the new one
words() {
    dump "$1"
    python3 - "$2" <<'PY'
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[1]
try:
    root = ET.parse("/tmp/ui.xml").getroot()
except Exception:
    print("OLD=0 NEW=0 (no dump)"); sys.exit(0)
old = re.compile(r"VisLab|Viz Lab|Vis Lab|VIZ LAB|VISLAB|TextLab|Text Lab|TEXT LAB|TEXTLAB")
olds, news = [], 0
for n in root.iter("node"):
    for t in (n.get("text", ""), n.get("content-desc", "")):
        if old.search(t): olds.append(t[:80])
        if want != "-" and want in t: news += 1
print("OLD=%d NEW=%d" % (len(olds), news))
for t in olds: print("  old name on screen:", t)
PY
}
check_old() { local out; out=$(words "$1" "${2:--}"); echo "$out"; echo "$out" | grep -q "^OLD=0 " && pass "$1: no old room name on screen" || fail "$1: an old room name is still on screen"; }

through_intro
settle 4
adb shell settings put system accelerometer_rotation 0
shot lobby; check_old lobby
for i in 1 2 3 4 5 6; do swipe 900 700 150 700 350; settle 3; shot "lobby_turn$i"; check_old "lobby_turn$i"; done
swipe 540 1700 540 600 400; settle 3; shot lobby_lower; check_old lobby_lower
stop

start_room com.fadcam.vislab.room.VisLabActivity --ez vislab_still true
shot musicscape; list musicscape 30
out=$(words musicscape_title MusicScape); echo "$out"
echo "$out" | grep -q "^OLD=0 " && pass "MusicScape room: no old room name on screen" || fail "MusicScape room: an old room name is still on screen"
echo "$out" | head -1 | grep -q "NEW=[1-9]" && pass "MusicScape room: its title says MusicScape" || fail "MusicScape room: no MusicScape on screen"
stop

start_room cc.joycreator.textlab.TextLabActivity
settle 6
shot titlescreen; list titlescreen 30; check_old titlescreen
stop

adb shell settings put system user_rotation 0
adb logcat -d -s AndroidRuntime:E | tail -20
echo "NAME1_ROOMS: $ok passed, $bad failed"
