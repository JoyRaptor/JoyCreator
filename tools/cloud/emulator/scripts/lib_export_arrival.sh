# LIB-x2 (owner 12-16: "it took a long time to show up, and sometimes it appeared, went away, then came back"):
# a finished export shows in the Library within about a second and the card count never dips. A real Joy Creator
# folder, a TEST project exported into it by the debug export door while the Library stays open in front. The Library
# logs every paint ("paint: N cards, quick|full pass", tag library).
#   A. The Library is open when the export finishes: a paint with one more card within 1.5 s, no dip for 5 s after.
#   B. Leave the Library and come back: no paint of that read shows fewer cards than before (the old quick pass
#      dropped every folder file and the walk put them back).
# Sourced by run.sh.
HERE_LIB="${HERE_LIB:-$PWD/tools/cloud/emulator}"
. "$HERE_LIB/scripts/stu_timing_lib.sh"
SECS=3
DUR=$((SECS * 1000))
FOLDER=/sdcard/Documents/JoyCreatorTest
DOOR="$PKG/com.fadcam.ui.RoomDoorActivity"
PROJ=TEST-libx2-arrive
PASSN=0; FAILN=0
result() { if [ "$2" = 1 ]; then PASSN=$((PASSN+1)); echo "RESULT PASS  $1"; else FAILN=$((FAILN+1)); echo "RESULT FAIL  $1"; fi; }
finish() { echo "LIB_X2: $PASSN passed, $FAILN failed"; adb shell am force-stop "$PKG"; [ "$FAILN" = 0 ]; exit $?; }

adb shell mkdir -p "$FOLDER"
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
adb shell am force-stop "$PKG"
make_clip "$SECS" 640x360
seed_project "$PROJ" "TEST libx2 arrival" "$DUR" 1 none "TEST_libx2_clip"

paints() {   # epoch-ms count pass, one per paint, from logcat lines at or after $1 (epoch seconds)
    adb logcat -d -v epoch | awk -v t0="$1" '$1 + 0 >= t0' | grep -E " library *: paint: " \
        | sed -E 's/^ *([0-9]+)\.([0-9]{3}).*paint: ([0-9]+) cards, ([a-z]+) pass.*/\1\2 \3 \4/'
}

# The Library open and settled (its first full read done).
adb shell am start -n "$DOOR" -e room library >/dev/null; settle 14
shot lib_before
T_OPEN=$(adb shell date +%s | tr -d '\r')
BEFORE=$(adb logcat -d | grep -E " library *: paint: " | tail -1 | sed -E 's/.*paint: ([0-9]+) cards.*/\1/')
echo "cards before the export: ${BEFORE:-none}"
[ -n "$BEFORE" ] || { result "the Library logs its paints" 0; finish; }

# ── A: export while the Library stays in front ─────────────────────────────────────────────────────────────────────
T0=$(adb shell date +%s | tr -d '\r')
adb shell am start -n "$EXPORT_DEBUG" -e project_id "$PROJ" --ez keep_awake false >/dev/null
END=""
for i in $(seq 1 120); do
    sleep 3
    END=$(adb logcat -d -v epoch -s ExportService:* | awk -v t0="$T0" '$1 + 0 >= t0' | grep -m1 -E "Export completed|Export failed|Export cancelled")
    [ -n "$END" ] && break
done
settle 6
shot lib_after_export
echo "export end: $END"
echo "$END" | grep -q "completed" || { result "the export finished" 0; finish; }
T_DONE=$(echo "$END" | sed -E 's/^ *([0-9]+)\.([0-9]{3}).*/\1\2/')
paints "$T0" > /tmp/paintsA.txt
echo "== paints from the export's start (epoch-ms cards pass):"; cat /tmp/paintsA.txt
adb logcat -d | grep -E "LibraryArrivals|export arrived|placed " | tail -5
ARRIVE=$(awk -v n="$BEFORE" -v t="$T_DONE" '$1 >= t - 3000 && $2 >= n + 1 {print $1; exit}' /tmp/paintsA.txt)
if [ -n "$ARRIVE" ]; then
    DELTA=$((ARRIVE - T_DONE))
    echo "the new card painted ${DELTA} ms after the export completed"
    OK=0; [ "$DELTA" -le 1500 ] && OK=1
    result "A: the Library shows the new export within 1.5 s of its end (${DELTA} ms)" "$OK"
    DIP=$(awk -v n="$BEFORE" -v t="$ARRIVE" '$1 > t && $1 <= t + 5000 && $2 < n + 1 {print $2; exit}' /tmp/paintsA.txt)
    [ -z "$DIP" ] && result "A: no paint in the 5 s after shows fewer cards" 1 \
        || result "A: no paint in the 5 s after shows fewer cards (one showed $DIP)" 0
else
    result "A: the Library shows the new export within 1.5 s of its end (no paint with $((BEFORE + 1)) cards)" 0
fi

# ── B: leave and come back ────────────────────────────────────────────────────────────────────────────────────────
WITH=$((BEFORE + 1))
key 3; settle 4
T1=$(adb shell date +%s | tr -d '\r')
adb shell am start -n "$DOOR" -e room library >/dev/null; settle 14
shot lib_reopened
paints "$T1" > /tmp/paintsB.txt
echo "== paints of the reopened Library:"; cat /tmp/paintsB.txt
N_B=$(wc -l < /tmp/paintsB.txt)
LOW=$(awk -v n="$WITH" '$2 < n {print $2" ("$3")"; exit}' /tmp/paintsB.txt)
if [ "$N_B" -eq 0 ]; then result "B: the reopened Library painted" 0
elif [ -z "$LOW" ]; then result "B: reopening, every paint keeps the export ($N_B paints, none under $WITH cards)" 1
else result "B: reopening, every paint keeps the export (a paint showed $LOW, under $WITH: it vanished and came back)" 0
fi
FIRST_B=$(head -1 /tmp/paintsB.txt | awk '{print $2}')
echo "first paint of the reopened Library: ${FIRST_B:-none} cards"

# ── C: the editor's finished notice: Watch and Show in Library; Show in Library scrolls to the card ────────────────
EDITOR="$PKG/com.fadcam.ui.faditor.FaditorEditorActivity"
adb shell am start -n "$EDITOR" --es faditor_project_id "$PROJ" >/dev/null; settle 12
tap_text "Got it" >/dev/null 2>&1 && settle 2
T2=$(adb shell date +%s | tr -d '\r')
adb shell am start -n "$EXPORT_DEBUG" -e project_id "$PROJ" --ez keep_awake false >/dev/null
# The notice stays 8 s: tap Show in Library as soon as its place is logged, read everything else afterwards.
XY=""
for i in $(seq 1 240); do
    sleep 1
    XY=$(adb logcat -d -v epoch | awk -v t0="$T2" '$1 + 0 >= t0' | grep -o "pill 'Show in Library' at [0-9]*,[0-9]*" | tail -1 | sed 's/.* at //')
    [ -n "$XY" ] && break
    adb logcat -d -v epoch -s ExportService:* | awk -v t0="$T2" '$1 + 0 >= t0' | grep -q -E "Export failed|Export cancelled" && break
done
T3=$(adb shell date +%s | tr -d '\r')
[ -n "$XY" ] && adb shell input tap ${XY%,*} ${XY#*,}
settle 10
shot show_in_library
adb logcat -d -v epoch | awk -v t0="$T2" '$1 + 0 >= t0' | grep -E "ExportNotice|JoyBanner|Export completed|focus:" | tail -10
NOTICE=$(adb logcat -d -v epoch | awk -v t0="$T2" '$1 + 0 >= t0' | grep -c "ExportNotice: notice for folder:")
[ "$NOTICE" -ge 1 ] && result "C: the editor's finished notice knows the export's Library card" 1 \
    || result "C: the editor's finished notice knows the export's Library card" 0
WATCH=$(adb logcat -d -v epoch | awk -v t0="$T2" '$1 + 0 >= t0' | grep -c "pill 'Watch' at")
[ -n "$XY" ] && [ "$WATCH" -ge 1 ] && result "C: the notice has Watch and Show in Library" 1 \
    || result "C: the notice has Watch and Show in Library" 0
if [ -n "$XY" ]; then
    FOCUS=$(adb logcat -d -v epoch | awk -v t0="$T3" '$1 + 0 >= t0' | grep -o "focus: folder:.* at [0-9]*" | tail -1)
    echo "focus line: ${FOCUS:-none}"
    [ -n "$FOCUS" ] && result "C: Show in Library opens the Library at the new card ($FOCUS)" 1 \
        || result "C: Show in Library opens the Library at the new card" 0
    key 4; settle 3
fi

# clean up only what this run made
remove_project "$PROJ"
adb shell "ls $FOLDER" | tr -d '\r' | grep "TEST libx2" | while read -r f; do adb shell rm -f "'$FOLDER/$f'"; done
adb logcat -d -s AndroidRuntime:E | tail -20
key 3
finish
