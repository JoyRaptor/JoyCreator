# The finished film always has Watch, Share and Show in Library, however late the app hears where the film went (a tablet emulator
# showed none, 12-23). Three exports: news as it comes, 8 s late, and lost altogether (the app must look for the film itself).
# Upright and turned. Run it on "both" (phone and tablet). Emulator only: it turns the screen.
. "$HERE_LIB/lib_edge_studio.sh"
door() { adb shell am start -n "$PKG/com.fadcam.ui.RoomDoorActivity" -e room folder-news --ei ms "$1" >/dev/null; settle 2; }
rot() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; settle 4; }
put_back() { adb shell settings put system user_rotation 0; }
trap put_back EXIT
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
buttons() {   # <words>: all three whole on the screen, under the bar on top
    dump b; python3 - /tmp/ui.xml "$HERE_LIB" "$(adb shell dumpsys window displays | grep -m1 -oE 'cur=[0-9]+x[0-9]+' | cut -d= -f2)" <<'PY'
import sys
sys.path.insert(0, sys.argv[2]); import uia
W, H = map(int, sys.argv[3].split("x")); at = {n["rid"].split("/")[-1]: n["b"] for n in uia.nodes(sys.argv[1])}
bs = [at.get("export_btn_" + k) for k in ("watch", "share", "library")]; top = at.get("export_btn_back")
print("  screen", W, H, "watch, share, library", bs)
sys.exit(0 if all(b and b[0] >= 0 and b[2] <= W and b[3] <= H and b[3] - b[1] > 30 and (not top or b[1] >= top[3]) for b in bs) else 1)
PY
}
green() {   # the middle of the sheet's green "Export now", found in a picture: Joybot on the sheet never holds still, so its words often cannot be read
    adb exec-out screencap -p > /tmp/sheet.png
    python3 - <<'PY'
from PIL import Image
im = Image.open("/tmp/sheet.png").convert("RGB"); w, h = im.size; px = im.load(); rows = {}
for y in range(h // 2, h, 4):
    xs = [x for x in range(0, w, 4) if px[x, y][1] > 220 and 40 < px[x, y][0] < 170 and 120 < px[x, y][2] < 200]
    if len(xs) * 4 > w * .06: rows[y] = xs
if rows:
    ys = sorted(rows); xs = sorted(rows[ys[len(ys) // 2]]); print(xs[len(xs) // 2], ys[len(ys) // 2])
PY
}
export_one() {   # <name> <ms> <rotation>
    local i r=0 t0 at out
    open_studio TEST-buttons; for i in 1 2 3; do tap_text "Got it" >/dev/null 2>&1 || break; settle 1; done; settle 3
    in_studio || { say "FAIL Studio is not in front before $1"; exit 1; }
    door "$2"; rot "$3"; adb logcat -c
    for i in 1 2 3 4 5 6 7 8; do
        has export_progress_percent && break
        if [ $((i % 2)) = 1 ]; then
            has "Export now" || { tap_text btn_export >/dev/null 2>&1; settle 4; }
            tap_text "Export now" >/dev/null 2>&1; settle 3
        else at=$(green); echo "  green button: ${at:-not found}"; [ -n "$at" ] && tap $at; settle 3; fi
    done
    has export_progress_percent || { say "FAIL $1: the export did not start"; shot "$1_not_started"; exit 1; }
    for i in $(seq 1 150); do has "=100%" && has "Export complete" && break; sleep 4; done
    has "Export complete" || { say "FAIL $1: the export did not finish"; shot "$1_not_finished"; exit 1; }
    t0=$(date +%s); shot "$1_at_the_end"
    for i in $(seq 1 15); do buttons >/tmp/b.txt && { r=1; break; }; sleep 3; done
    cat /tmp/b.txt; shot "$1_buttons"; yes_no "$1: Watch, Share and Show in Library are there ($(( $(date +%s) - t0 )) s after the end)" $r
    rot $((1 - $3)); buttons && r=1 || r=0; shot "$1_turned"; yes_no "$1, turned: they are there too" $r
    rot 0
    # The fault is about the folder: a film that went anywhere else proves nothing.
    adb logcat -d | grep -E "Export saved to|LibraryArrivals|ExportNotice" | cut -c1-200 | tee /tmp/log1.txt
    grep "Export saved to" /tmp/log1.txt | grep -q "/" && say "FAIL $1: the film did not go into the Joy Creator folder"
}

adb shell mkdir -p /sdcard/Documents/JoyCreatorTest; adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
for i in 1 2 3; do   # the picker sometimes stops at the top of the storage
    choose_folder || echo "choose_folder stopped early"
    has "Make my Joy Creator folder" || break
done
has "Make my Joy Creator folder" && { say "FAIL no Joy Creator folder was chosen"; exit 1; }
adb shell settings put global animator_duration_scale 0; pip install --quiet pillow >/dev/null 2>&1 || pip install --quiet --user --break-system-packages pillow >/dev/null 2>&1
mkdir -p $M; vid short 640x360 2
proj TEST-buttons '{"clips":[c("short",2000)]}'
export_one late 8000 0
export_one lost -1 1
export_one usual 0 0
tap_text export_btn_share >/dev/null 2>&1; settle 4; shot share_sheet
adb shell dumpsys activity activities | grep -m1 -E "mResumedActivity|topResumedActivity" | grep -qiE "chooser|resolver|intentresolver" && r=1 || r=0; yes_no "Share opens the share sheet" $r
calm "the whole walk"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
