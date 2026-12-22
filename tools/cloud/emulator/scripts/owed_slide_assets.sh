# W1-P023 (AI slide placed as an object on top, one undo) and W1-P024 (asset browser folder star, pinned file first).
. "$HERE_LIB/lib_owed.sh"
cat > /tmp/owed_slide.html <<'HTML'
<!doctype html><html><head><meta charset="utf-8">
<style>html,body{margin:0;padding:0;background:transparent;}#stage{width:1080px;height:1920px;display:flex;align-items:center;justify-content:center;}
#label{font-size:140px;color:#ff2bd6;font-weight:800;}</style></head><body>
<div id="stage"><div id="label">TEST SLIDE</div></div>
<script src="gsap.min.js"></script>
<script src="faditor_runtime.js"></script>
<script>const tl = gsap.timeline({ paused: true });
tl.from("#label", { opacity: 0, duration: 0.3 }).to("#label", { duration: 2.7 });
Faditor.register(tl, 3000);</script>
</body></html>
HTML
make_test_png /tmp/owed_pin.png
adb push /tmp/owed_slide.html /sdcard/Download/owed_slide.html >/dev/null
adb shell mkdir -p /sdcard/Download/OwedAssets
adb push /tmp/owed_pin.png /sdcard/Download/OwedAssets/owed_a.png >/dev/null
adb push /tmp/owed_pin.png /sdcard/Download/OwedAssets/owed_b.png >/dev/null
through_intro; settle 3
adb shell pm enable com.android.documentsui >/dev/null 2>&1 || true; adb shell pm enable com.google.android.documentsui >/dev/null 2>&1 || true
counts() { project_json "$1" | python3 -c 'import json,sys; t=json.load(sys.stdin)["timeline"]; print({k:len(v) for k,v in t.items() if isinstance(v,list) and v})'; }
pick_in_picker() {   # <file name>: go to Downloads if the picker opened elsewhere, and only say yes when the file is there
    listing picker 30
    if ! has "$1"; then tap_text "Show roots" >/dev/null 2>&1 || tap 70 110; settle 3; shot picker_roots
        tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 4; shot picker_downloads; fi
    has "$1" || return 1
    tap_text "$1" >/dev/null 2>&1
}

seed_project TEST-p023 "TEST p023" '{"clips":[],"rippleMode":"ripple","textOverlays":[{"id":"TEST-t1","text":"ONE","colorInt":-1,"centerX":0.5,"centerY":0.2,"sizeFraction":0.1,"startMs":0,"endMs":5000}]}'
open_studio TEST-p023
echo "before: $(counts TEST-p023)"
# the Add tool may be scrolled out of the toolbar: swipe it one way, then the other, until it shows
for d in L L L L R R R R R R R R; do has tool_add_asset && break; if [ $d = L ]; then swipe 950 2112 200 2112 300; else swipe 200 2112 950 2112 300; fi; settle 1; done
shot p023_toolbar; listing p023_toolbar 130
tap_text tool_add_asset >/dev/null 2>&1; settle 3; shot p023_add
has "AI slide" || { swipe 540 1900 540 900 400; settle 2; }
if tap_text "AI slide" >/dev/null 2>&1; then
    settle 3; shot p023_sheet; listing p023_sheet 30
    if tap_text "An object on top" >/dev/null 2>&1; then
        settle 1; shot p023_object_chosen
        tap_text "Import" >/dev/null 2>&1; settle 5; shot p023_picker
        if pick_in_picker owed_slide; then
            settle 20; shot p023_added; listing p023_added 60
            # the slide fades in from nothing: drag the timeline to about a second and a half and look
            swipe 800 1716 640 1716 1500; settle 15; shot p023_drawn
            swipe 640 1716 900 1716 600; settle 5
            echo "after import: $(counts TEST-p023)"
            tap_text btn_undo >/dev/null 2>&1; settle 4; shot p023_undone
            echo "after one undo: $(counts TEST-p023)"
        else shot p023_no_file; fail "P023 the test slide was not in the picker"; fi
    else fail "P023 no 'An object on top' choice"; fi
else listing p023_add 40; fail "P023 no AI slide row under Add"; fi

open_studio TEST-p023
if tap_text "Media browser" >/dev/null 2>&1; then
    settle 4; shot p024_browser; listing p024_browser 50
    has "Pin this folder" || { tap_text "push_pin" >/dev/null 2>&1; settle 4; shot p024_picker; listing p024_picker 30
        has "OwedAssets" || { tap_text "Show roots" >/dev/null 2>&1; settle 2; tap_text "=Downloads" >/dev/null 2>&1; settle 3; }
        tap_text "OwedAssets" >/dev/null 2>&1; settle 3; shot p024_in_folder
        tap_text "ALLOW ACCESS TO" >/dev/null 2>&1 || tap_text "USE THIS FOLDER" >/dev/null 2>&1 || tap_text "Use this folder" >/dev/null 2>&1; settle 3
        tap_text "=ALLOW" >/dev/null 2>&1; settle 5; }
    shot p024_folder; listing p024_folder 50
    if tap_text "Pin this folder" >/dev/null 2>&1; then
        settle 3; shot p024_starred; listing p024_starred 50
        has "Unpin this folder" && has "Open pinned folder" && pass "P024 the star pins the folder and its chip shows" || fail "P024 no filled star or chip"
        # the pin badge sits at the lower left of the second tile
        read -r L T R B <<< "$(bounds "=owed_b")"
        if [ -n "${B:-}" ]; then tap 353 314; settle 3; shot p024_file_pinned; listing p024_file_pinned 50
            a=$(bounds "=owed_a" | cut -d' ' -f1); b=$(bounds "=owed_b" | cut -d' ' -f1); echo "left edge owed_a=$a owed_b=$b"
            [ -n "$a" ] && [ -n "$b" ] && [ "$b" -lt "$a" ] && pass "P024 the pinned file sorts first" || fail "P024 the pinned file did not move first"
        else fail "P024 no owed_b tile"; fi
    else fail "P024 no folder star"; fi
else listing p024_no_button 60; fail "P024 no Asset browser button"; fi
