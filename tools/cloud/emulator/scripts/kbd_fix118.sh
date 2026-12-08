# Row 118, AI settings: a tap in each box, keyboard up, picture. Joybot's animation keeps the window dump from
# settling, so the boxes are tapped at fixed points of the 1080x2220 phone.
. "$HERE_LIB/scripts/kbd_brush_chat_common.sh"
through_intro
settle 3
tap_text "demo project" >/dev/null 2>&1; settle 20
for k in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 2; done
tap_text "btn_ai_assistant" >/dev/null 2>&1; settle 10
tap_text "id/chat_settings" >/dev/null 2>&1; settle 5
shot r118_closed
one() { adb shell input tap "$2" "$3"; settle 4; echo "$1: $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1)" >> "$OUT/res.txt"; shot "$1"; close_kbd; settle 2; }
one r118_key 400 332
one r118_model 400 524
one r118_address 400 836
cat "$OUT/res.txt"
exit 0
