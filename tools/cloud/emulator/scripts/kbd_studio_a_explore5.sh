# Row 14 again, the title drawer scrolled to its shadow row (13), and the object menu by way of a cross-fade (19).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
run_rows "0" 14
fresh 0; text_drawer
swipe 540 390 540 120 700; settle 2; look text_scroll1
swipe 540 390 540 120 700; settle 2; look text_scroll2
xf_seed
fresh 0; adb shell input tap 777 2013; settle 3; look xf_sheet
tl_tap text 3; look xf_text
cat "$OUT/real.txt"
