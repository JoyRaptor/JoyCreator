# Shadow angle upright twice more (13); sideways: effect look (23), version chip rows (16, 34), sound drawer opened (20).
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
. "$HERE_LIB/scripts/kbd_studio_a_routes.sh"
seed
for n in a b; do
    ROT=0; fresh 0
    if r13; then typing row13${n}_up; else note "row13${n}_up: ROUTE STOPPED"; fi
done
r23() {
    tool tool_adjustment || return 1
    adb shell input tap 1865 441; settle 3; shot r23_more
    has "Save look" || { swipe 1800 560 1800 250 900; settle 3; shot r23_slid; }
    go "Save look" 3
}
# the version chips are slid along until the first one is in the narrow panel
chips() { tx_open || return 1; swipe 2005 295 2120 295 600; settle 2; swipe 2005 295 2120 295 600; settle 2; shot chips; }
r16() { chips && { hold_text "● " 1200; settle 3; go "Import timestamped" 3; }; }
r34() { chips && { hold_text "● " 1200; settle 3; go "Rename" 3; }; }
run_rows "1" 23 16 34
ROT=1; fresh 1; tl_double sound; got_it; adb shell input tap 1865 423; settle 3; shot sound_more; list_ui sound_more
cat "$OUT/real.txt"
