# 12-11: the lobby's search palette on a wide window keeps to Settings' centred reading column (640 dp), both ways
# round; a phone held upright keeps it the full width. Measures the search field from the UI tree. Sourced by run.sh.
. "$HERE_LIB/lib_app.sh"

ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 7; }

PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1"; }
DENS=$(adb shell wm density | tr -d '\r' | awk -F': ' '{print $NF}' | tail -1)

# fdump: a fresh tree (a failed dump leaves the last one behind)
fdump() { for _ in 1 2 3; do adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1; dump "$1" && [ -s /tmp/ui.xml ] && return 0; sleep 1; done; return 1; }

# measure <stem>: open the palette with the magnifier, check the field's width and centre, close it
# no_anr: the tablet33 emulator's launcher sometimes shows "isn't responding" over the app (run 48760723641): Wait
no_anr() {
    for _ in 1 2 3; do
        fdump anr_check
        python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "isn't responding" | grep -qx 0 && return 0
        echo "a system 'isn't responding' dialog is up: Wait"
        tap_text "=Wait" || key 4
        settle 3
    done
}

measure() {
    no_anr
    fdump "$1_lobby"
    local t
    for t in 1 2 3; do tap_text "Search everything" && break; no_anr; settle 2; done

    settle 3
    fdump "$1_opened"
    python3 -c '
import xml.etree.ElementTree as ET,sys
sys.exit(0 if any(n.get("class")=="android.widget.EditText" for n in ET.parse("/tmp/ui.xml").getroot().iter("node")) else 1)' \
        || { bad "$1: the palette did not open"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -15; return; }
    shot "$1_palette"
    local B=""
    for _ in 1 2 3; do
        fdump "$1_palette"
        B=$(python3 -c '
import re, xml.etree.ElementTree as ET
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    if n.get("class") == "android.widget.EditText" or "Find a room" in (n.get("text") or ""):
        print(" ".join(re.findall(r"\d+", n.get("bounds")))); break' 2>/dev/null)
        [ -n "$B" ] && break; sleep 1
    done
    key 4; settle 1; key 4; settle 2
    [ -z "$B" ] && { bad "$1: no search field in the tree"; return; }
    set -- "$1" $B
    local W SZ
    SZ=$(adb shell wm size | tr -d '\r' | awk -F': ' '{print $NF}' | tail -1)
    W=$(fdump "$1_after" >/dev/null; python3 - "$2" "$4" "$DENS" "$1" <<'P'
import sys, re, xml.etree.ElementTree as ET
x0, x1, dens = int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3])
r = ET.parse("/tmp/ui.xml").getroot()
w = max(int(re.findall(r"\d+", n.get("bounds"))[2]) for n in r.iter("node") if n.get("bounds"))
print(w, x0, x1, round((x1 - x0) * 160 / dens), round(w * 160 / dens))
P
)
    set -- "$1" $W
    local stem=$1 sw=$2 fx0=$3 fx1=$4 fdp=$5 swdp=$6
    echo "$stem: screen ${sw}px (${swdp} dp), field ${fx0}-${fx1} (${fdp} dp), density $DENS"
    if [ "$swdp" -ge 700 ]; then
        [ "$fdp" -le 640 ] && ok "$stem: field ${fdp} dp fits the 640 dp column" || bad "$stem: field ${fdp} dp, wider than the column"
        local mid=$(( (fx0 + fx1) / 2 )) off
        off=$(( (mid - sw / 2) * 160 / DENS )); off=${off#-}
        [ "$off" -le 40 ] && ok "$stem: centred (${off} dp off)" || bad "$stem: ${off} dp off centre"
    else
        [ "$fdp" -ge $(( swdp * 60 / 100 )) ] && ok "$stem: narrow window keeps the full width (${fdp} of ${swdp} dp)" \
            || bad "$stem: narrow window squeezed (${fdp} of ${swdp} dp)"
    fi
}

through_intro
settle 5
for _ in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
rot 0; measure rot0
rot 1; measure rot1
rot 0
echo "palette_column: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
