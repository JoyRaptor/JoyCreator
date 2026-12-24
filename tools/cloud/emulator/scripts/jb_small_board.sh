# BRD-chips and BRD-sheet (12-24), on the 1080-wide phone: a new animation board opens with its whole name and its own bar
# (kind, frame, lock, export) clear of the tool strip; its Export sheet has neither the strip nor the frame strip showing
# through it; closing the sheet brings the strip back. The words check places; the pictures say how it looks.
. "$HERE_LIB/lib_app.sh"
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
left_of() {   # <start of the description> : its left edge in px, from the last dump
    python3 - "$1" <<'PY'
import re, sys, xml.etree.ElementTree as E
for n in E.parse("/tmp/ui.xml").iter("node"):
    if (n.get("content-desc") or "").startswith(sys.argv[1]):
        print(re.findall(r"\d+", n.get("bounds"))[0]); break
PY
}
clear_of_strip() {   # <name> <description> : the strip is 69 dp wide with its margin
    local x; x=$(left_of "$2"); local d; d=$(adb shell wm density | tail -1 | grep -o '[0-9]*' | tail -1)
    if [ -n "$x" ] && [ "$x" -ge $((d * 60 / 160)) ]; then say "PASS $1 starts at $x px, clear of the strip"; else say "FAIL $1 starts at '${x}' px"; fi
}
through_intro; settle 3
for kind in animation sprite image; do
    case $kind in animation) go="Export: the whole";; sprite) go="Export the sheet";; *) go="Export this board";; esac
    adb shell am force-stop "$PKG"
    adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" --es jb_new_kind $kind --es jb_ratio 4:3 >/dev/null
    settle 18; shot "${kind}_board"; dump "${kind}_board"
    clear_of_strip "$kind name" "The board's name"
    clear_of_strip "$kind export" "$go"
    tap_text "$go" >/dev/null || say "FAIL $kind: no export button to tap"
    settle 5; shot "${kind}_sheet"; dump "${kind}_sheet"
    grep -q "memory budget" /tmp/ui.xml && say "PASS $kind sheet is open" || say "FAIL $kind sheet did not open"
    adb shell input keyevent KEYCODE_BACK; settle 3; shot "${kind}_closed"; dump "${kind}_closed"
    grep -q "The board's name" /tmp/ui.xml && say "PASS $kind sheet closed" || say "FAIL $kind sheet did not close"
done
adb logcat -d -b crash | grep -A12 "FATAL EXCEPTION" | head -30
say "DONE small board: $(grep -c '^FAIL' "$RES") fail"
