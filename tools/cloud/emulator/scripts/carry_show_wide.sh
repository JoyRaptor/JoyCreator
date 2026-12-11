# FX1-b (12-11): Joybot's carry show (JoyBrush board -> Studio, into an existing project) on a wide or sideways screen.
# For each way round in $CARRY_ROTS (default: tablet "0 1" = sideways then upright; phone "1" = sideways): the export
# sheet's Send to Studio, the question with Joybot (shot + its card measured inside the screen), the show recorded
# (carry_<rot>.mp4), and Studio opened on the project. Checks are printed PASS/FAIL; a summary line ends the log.
. "$HERE_LIB/lib_app.sh"

ORIG_USER_ROT=$(adb shell settings get system user_rotation 2>/dev/null | tr -d '\r')
ORIG_ACCEL=$(adb shell settings get system accelerometer_rotation 2>/dev/null | tr -d '\r')
restore_rotation() {
    adb shell settings put system accelerometer_rotation "${ORIG_ACCEL:-1}"
    adb shell settings put system user_rotation "${ORIG_USER_ROT:-0}"
}
trap restore_rotation EXIT
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 6; }

PASS=0; FAIL=0
ok() { PASS=$((PASS+1)); echo "PASS $1"; }
bad() { FAIL=$((FAIL+1)); echo "FAIL $1"; }
fdump() { for _ in 1 2 3; do adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1; dump "$1" && [ -s /tmp/ui.xml ] && return 0; sleep 1; done; return 1; }
no_anr() {
    for _ in 1 2 3; do
        fdump anr_check
        python3 "$HERE_LIB/uia.py" count /tmp/ui.xml "isn't responding" | grep -qx 0 && return 0
        echo "a system 'isn't responding' dialog is up: Wait"
        tap_text "=Wait" || key 4
        settle 3
    done
}
top() { adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity' | tr -d '\r'; }

# The physical shape decides which rotation is upright (the tablet AVD is landscape by nature).
SIZE=$(adb shell wm size | tr -d '\r' | awk -F': ' '{print $NF}' | tail -1)
PW=${SIZE%x*}; PH=${SIZE#*x}
if [ "$PW" -gt "$PH" ]; then DEF_ROTS="0 1"; else DEF_ROTS="1"; fi
ROTS=${CARRY_ROTS:-$DEF_ROTS}
echo "physical ${SIZE}; ways round: $ROTS"

# --- set up: a folder, an existing project, a drawing board (as send_to_studio.sh)
adb shell mkdir -p /sdcard/Documents/JoyCreatorTest
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 15
launch_app; settle 10
for label in "Start creating" "Continue" "Skip" "Not now" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
choose_folder || echo "choose_folder stopped early"
shot after_folder
# the picker off again (as run.sh left it), or the app asks for its folder again on the next start
adb shell pm disable-user --user 0 com.android.documentsui >/dev/null 2>&1 || true
adb shell pm disable-user --user 0 com.google.android.documentsui >/dev/null 2>&1 || true
no_anr
# choose_folder can leave the app on the folder page (run 48769173164): start again on the lobby
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 10
for label in "Start creating" "Got it"; do tap_text "$label" >/dev/null 2>&1 && settle 3; done
no_anr
tap_text "Start one" >/dev/null 2>&1 || tap_text "New" >/dev/null 2>&1; settle 4
tap_text "Blank audio project" >/dev/null 2>&1; settle 14; shot project_exists
adb shell am force-stop "$PKG"; settle 3; launch_app; settle 9
no_anr
# new_board: Joybot > Create something > Drawing or painting > Square (an image board with Export this board)
new_board() {
    tap_text "Joybot" >/dev/null 2>&1; settle 4
    wait_for "Create something" 25 >/dev/null; tap_text "Create something" >/dev/null 2>&1; settle 3
    wait_for "Drawing or painting" 30 >/dev/null; tap_text "Drawing or painting" >/dev/null 2>&1; settle 3
    wait_for "Square" 20 >/dev/null; tap_text "Square" >/dev/null 2>&1 || tap_text "1:1" >/dev/null 2>&1; settle 14
}
new_board
shot board_ready

# back_to_board: reopen the board from the lobby (its recents card)
back_to_board() {
    adb shell am force-stop "$PKG"; settle 3; launch_app; settle 9
    no_anr
    new_board          # reopening "Drawing" from the lobby gives the plain drawing, not the board (run 48767713483)
}

# the export sheet, Send to Studio, its Export button (the lowest "Export" on screen, found by its words)
send_it() {
    tap_text "Export this board" >/dev/null 2>&1 || { echo "no export control found"; return 1; }
    settle 4
    tap_text "=Send to Studio" >/dev/null 2>&1; settle 2
    fdump sheet
    local XY
    XY=$(python3 - <<'P'
import re, xml.etree.ElementTree as ET
best = None
for n in ET.parse("/tmp/ui.xml").getroot().iter("node"):
    t = (n.get("text") or "").strip().lower()
    dsc = (n.get("content-desc") or "").strip().lower()
    # the sheet's big button has no text, its words are its description: "Export Image, This board, ..."
    if (t == "export" or dsc == "export" or dsc.startswith("export image") or dsc.startswith("export ")) \
            and n.get("clickable") == "true" and n.get("bounds"):
        x0, y0, x1, y1 = map(int, re.findall(r"\d+", n.get("bounds")))
        if best is None or y0 > best[1]:
            best = ((x0 + x1) // 2, (y0 + y1) // 2)
if best: print(best[0], best[1])
P
)
    [ -z "$XY" ] && { echo "no Export button in the sheet"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -30; return 1; }
    tap $XY
    settle 7
}

first=1
for R in $ROTS; do
    echo "== way round $R"
    [ "$first" = 1 ] || back_to_board
    first=0
    rot "$R"
    settle 4
    no_anr
    SW=$(adb shell dumpsys window displays | grep -m1 -oE 'cur=[0-9]+x[0-9]+' | cut -d= -f2)
    [ -z "$SW" ] && { fdump size; SW=$(python3 -c "import re,xml.etree.ElementTree as E; b=[list(map(int,re.findall(r\"\\d+\",n.get(\"bounds\")))) for n in E.parse(\"/tmp/ui.xml\").getroot().iter(\"node\") if n.get(\"bounds\")]; print(str(max(x[2] for x in b))+\"x\"+str(max(x[3] for x in b)))"); }
    echo "screen now $SW"
    shot "r${R}_board"
    if ! send_it; then bad "r$R: could not send the board"; key 4; settle 2; continue; fi
    # "Preparing board..." first; the question comes once the board is saved (the tree is unreadable while he moves)
    wait_for "Untitled audio" 40 >/dev/null || echo "no question seen within 40 s"
    settle 2
    shot "r${R}_question"
    fdump "r${R}_question"
    # the question: the project row is on screen, and its card is inside the screen
    python3 - "$SW" "$R" > /tmp/carry_q.txt <<'P'
import re, sys, xml.etree.ElementTree as ET
w, h = map(int, sys.argv[1].split("x"))
ns = [n for n in ET.parse("/tmp/ui.xml").getroot().iter("node") if n.get("bounds")]
def b(n): return tuple(map(int, re.findall(r"\d+", n.get("bounds"))))
row = [n for n in ns if "untitled audio" in (n.get("text") or "").lower()]
print("PASS" if row else "FAIL", f"r{sys.argv[2]}: the question lists the existing project")
panel = [n for n in ns if (n.get("resource-id") or "").endswith("parentPanel")]
if panel:
    x0, y0, x1, y1 = b(panel[0])
    inside = x0 >= 0 and y0 >= 0 and x1 <= w and y1 <= h
    print("PASS" if inside else "FAIL", f"r{sys.argv[2]}: the question card {x0},{y0}-{x1},{y1} is inside the {w}x{h} screen")
    room = h - y1
    print(f"INFO r{sys.argv[2]}: {room}px under the card for Joybot's seat")
else:
    print("INFO", f"r{sys.argv[2]}: no parentPanel in the tree")
P
    cat /tmp/carry_q.txt
    PASS=$((PASS + $(grep -c '^PASS' /tmp/carry_q.txt))); FAIL=$((FAIL + $(grep -c '^FAIL' /tmp/carry_q.txt)))
    # record the show: pick the project, Studio opens
    adb shell rm -f "/sdcard/carry_$R.mp4"
    adb shell screenrecord --time-limit 15 "/sdcard/carry_$R.mp4" & REC=$!
    sleep 1
    tap_text "Untitled audio" >/dev/null 2>&1 || bad "r$R: no project row to tap"
    wait $REC 2>/dev/null
    adb pull "/sdcard/carry_$R.mp4" "$OUT/carry_$R.mp4" >/dev/null 2>&1 && echo "recording carry_$R.mp4 ($(stat -c %s "$OUT/carry_$R.mp4") bytes)"
    settle 3
    shot "r${R}_landed"
    T=$(top); echo "top: $T"
    echo "$T" | grep -qi "faditor\|Editor" && ok "r$R: Studio opened on the project" || bad "r$R: Studio did not open ($T)"
done
rot 0
echo "carry_show_wide: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
