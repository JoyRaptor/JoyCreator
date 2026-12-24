# HYG5-b 12-22: four of STATE's old "~" rows, looked at on an emulator. Emulator only. Sourced by run.sh.
#   1 QR scanner: reads a code from a picture (the emulator's camera cannot be shown one)
#   2 Clock widget: Shortcuts & Widgets puts it on the home screen, and it shows the time
#   3 Slides by copy and paste: Copy slide prompt fills the clipboard; the HTML on the clipboard becomes a slide
#   4 Dope sheet: opens for a sprite with an animation (a picture to look at)
. "$HERE_LIB/lib_app.sh"
adb shell pm clear "$PKG" >/dev/null 2>&1; adb logcat -b all -c 2>/dev/null; adb shell settings put system user_rotation 0
RES="$OUT/result.txt"; : > "$RES"
say() { echo "$1" | tee -a "$RES"; }
F=/sdcard/Documents/JoyCreatorTest
adb shell mkdir -p "$F" /sdcard/Download
adb shell pm enable com.android.documentsui >/dev/null 2>&1; settle 10
through_intro; settle 2
choose_folder || echo "choose_folder stopped early"
. "$HERE_LIB/lib_owed.sh"      # after the folder step: its own dump gave the system picker trouble (run 51174246421)
adb shell am force-stop "$PKG"; launch_app; settle 8
has "First, choose where your work lives" && { say "FAIL 0 the folder step did not finish"; exit 1; }
for p in CAMERA RECORD_AUDIO; do adb shell pm grant "$PKG" android.permission.$p 2>/dev/null; done

echo "######## 1: QR scanner"
python3 -m pip install -q --break-system-packages segno >/dev/null 2>&1 || python3 -m pip install -q segno >/dev/null 2>&1
python3 -c "import segno; segno.make('TEST-QR-hello-1222').save('/tmp/TEST_qr.png', scale=12, border=6)" && adb push /tmp/TEST_qr.png /sdcard/Download/TEST_qr.png >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/TEST_qr.png >/dev/null 2>&1
adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/com.fadcam.MainActivity" --ez open_shortcuts_widgets true >/dev/null; settle 8
key 4; settle 3; shot settings; dump settings
tap 540 2060; settle 2; adb shell input text "barcode"; settle 2; key 4; settle 2; shot qr_found   # rows off the screen are in the reading too, so search
tap_text "=QR scanner" >/dev/null 2>&1; settle 5; shot qr_open; listing qr_open 24
adb shell dumpsys activity activities | grep -iE "ResumedActivity" | grep -q QRScannerActivity && say "PASS 1 the QR scanner opens" || say "FAIL 1 the QR scanner did not open"
tap_text "qr_gallery" >/dev/null 2>&1; settle 5; shot qr_picker; listing qr_picker 24
has "TEST_qr" || { tap_text "Show roots" >/dev/null 2>&1; settle 2; tap_text "=Downloads" >/dev/null 2>&1 || tap_text "Downloads" >/dev/null 2>&1; settle 3; }
tap_text "TEST_qr" >/dev/null 2>&1; settle 5; shot qr_read; listing qr_read 30
has "TEST-QR-hello-1222" && say "PASS 1 it reads the words of a QR code in a picture" || say "FAIL 1 the QR code's words are not on the screen"

echo "######## 2: Clock widget"
adb shell am force-stop "$PKG"; adb shell am start -n "$PKG/com.fadcam.MainActivity" --ez open_shortcuts_widgets true >/dev/null; settle 8; shot shortcuts
tap 540 1640; settle 3; shot clock_sheet
tap_text "Add to Home screen" >/dev/null 2>&1; settle 4; shot clock_asks; listing clock_asks 16
tap_text "Add automatically" >/dev/null 2>&1; settle 5   # its title says "Add to Home screen" too
adb shell dumpsys appwidget > "$OUT/appwidget.txt"
sed -n '/^Widgets/,/^Hosts/p' "$OUT/appwidget.txt" | grep -q ClockWidgetProvider && say "PASS 2 the clock widget is on the home screen" || say "FAIL 2 no clock widget was placed"
key 3; settle 3; shot clock_home; swipe 900 1200 200 1200 200; settle 2; shot clock_home2; listing clock_home2 30
# It keeps the right time with the app stopped, over two minutes (its picture used to be redrawn by an alarm)
adb shell am force-stop "$PKG"; sleep 130; dump clock_later; shot clock_later
W=$(sed 's/<node/\n<node/g' /tmp/ui.xml | grep 'id/clock_time"' | sed -n 's/.* text="\([^"]*\)".*/\1/p'); N=$(adb shell date +%-I:%M | tr -d '\r')
[ -n "$W" ] && [ "$W" = "$N" ] && say "PASS 2 the widget shows the time now ($W)" || say "FAIL 2 the widget shows '$W', the phone says $N"
adb shell date

echo "######## 4: Dope sheet"
python3 - "$HERE_LIB/assets/sprite_fx/project.json" <<'PY'
import json, sys
p = json.load(open(sys.argv[1], encoding="utf-8")); p["id"] = "TEST-dope"; p["name"] = "TEST dope"
p["spriteSheets"][0]["presets"] = [{"id": "walk", "name": "Walk", "type": "loop", "fps": 8.0, "frames": [0, 1, 2, 3]}]
json.dump(p, open("/tmp/dope.json", "w", encoding="utf-8")); print({k: len(v) for k, v in p["timeline"].items() if isinstance(v, list) and v})
PY
adb push /tmp/dope.json /data/local/tmp/dope.json >/dev/null; adb push "$HERE_LIB/assets/sprite_fx/sheet.png" /data/local/tmp/dope.png >/dev/null
P=files/faditor/projects/TEST-dope
adb shell "run-as $PKG mkdir -p $P && run-as $PKG cp /data/local/tmp/dope.json $P/project.json && run-as $PKG cp /data/local/tmp/dope.png $P/sheet.png"
open_studio TEST-dope; shot dope_studio; tap 540 760; settle 4; shot dope_selected; listing dope_selected 90
has "Dope sheet" || { tap 181 2130;   # Sprites, second on the bar once a sprite is chosen
 settle 4; shot dope_palette; listing dope_palette 90; }
tap 949 2178; settle 4; shot dope_open; listing dope_open 90   # the layers mark; the reading gives it no place, so by position (picture 16 of run 51192959702)
adb shell dumpsys activity activities | grep -iE "ResumedActivity" | grep -q FaditorEditorActivity && echo "LOOK 4 dope_open" || say "FAIL 4 the tap left the editor"

echo "######## 3: slides by copy and paste"
cat > /tmp/TEST_slide.md <<'HTML'
<!doctype html><html><head><meta charset="utf-8"><style>html,body{margin:0;padding:0;background:#102040;}#stage{width:1080px;height:1920px;display:flex;align-items:center;justify-content:center;}#label{font-size:140px;color:#ff2bd6;font-weight:800;}</style></head><body><div id="stage"><div id="label">PASTED</div></div><script src="gsap.min.js"></script><script src="faditor_runtime.js"></script><script>const tl = gsap.timeline({ paused: true });tl.to("#label", { duration: 3 });Faditor.register(tl, 3000);</script></body></html>
HTML
adb push /tmp/TEST_slide.md "$F/TEST_slide.md" >/dev/null
seed_project TEST-paste "TEST paste" '{"clips":[],"rippleMode":"ripple","textOverlays":[{"id":"TEST-t1","text":"ONE","colorInt":-1,"centerX":0.5,"centerY":0.2,"sizeFraction":0.1,"startMs":0,"endMs":5000}]}'
slide_sheet() {
    for d in L L L L R R R R R R R R; do has tool_add_asset && break; if [ $d = L ]; then swipe 950 2112 200 2112 300; else swipe 200 2112 950 2112 300; fi; settle 1; done
    tap_text tool_add_asset >/dev/null 2>&1; settle 3
    has "AI slide" || { swipe 540 1900 540 900 400; settle 2; }
    tap_text "AI slide" >/dev/null 2>&1; settle 3
}
note() { adb shell am start -n "$PKG/com.fadcam.ui.library.DocEditActivity" --es doc_path "$1" >/dev/null; settle 6; }
open_studio TEST-paste; slide_sheet; shot slide_sheet; tap_text "Copy slide prompt" >/dev/null 2>&1; settle 2; shot prompt_copied
# what the clipboard holds, read by pasting it into a note
adb shell "printf 'x\n' > $F/TEST_clip.md"; note TEST_clip.md; tap_text "=Edit" >/dev/null 2>&1; settle 1; tap 500 700; settle 1
key 279; settle 6; shot prompt_pasted; key 4; settle 1; key 4; settle 5
N=$(adb shell cat "$F/TEST_clip.md" | wc -c); echo "the prompt on the clipboard: $N letters"
[ "$N" -gt 500 ] && adb shell grep -qi "gsap" "$F/TEST_clip.md" && say "PASS 3 the slide prompt is on the clipboard ($N letters)" || say "FAIL 3 the prompt is not on the clipboard ($N letters)"
note TEST_slide.md; tap_text "=Edit" >/dev/null 2>&1; settle 1; tap 500 700; settle 1
hold 300 300 1200; settle 2; tap 754 155; settle 2; shot html_selected; key 278; settle 2; shot html_copied; key 4; settle 1; key 4; settle 4
open_studio TEST-paste; slide_sheet; tap_text "Paste slide HTML" >/dev/null 2>&1; settle 25; shot slide_pasted; listing slide_pasted 60
key 3; settle 4
project_json TEST-paste > "$OUT/paste.json"
python3 - "$OUT/paste.json" <<'PY' && say "PASS 3 the pasted HTML is a slide in the project" || say "FAIL 3 no slide in the project after pasting"
import json, sys
t = json.load(open(sys.argv[1]))["timeline"]; s = json.dumps(t)
print({k: len(v) for k, v in t.items() if isinstance(v, list) and v})
sys.exit(0 if len(t.get("clips", [])) >= 1 and "slide" in s.lower() else 1)
PY

adb logcat -d -b crash > "$OUT/crash.txt"
if ! grep -q "Process: $PKG" "$OUT/crash.txt"; then say "PASS no crash"
elif [ "$(grep -c "Process: $PKG" "$OUT/crash.txt")" = 1 ] && grep -q "FFmpegKit failed to start" "$OUT/crash.txt"; then say "NOTE the slide's video cannot be made here: this emulator has no FFmpeg library (phones have it)"
else say "FAIL the app closed"; fi
cat "$RES"
echo "script done"
! grep -q "^FAIL" "$RES"
