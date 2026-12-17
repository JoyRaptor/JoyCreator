# EXP + PLAIN (12-16): a refused export leaves no empty file behind, and the refusal reads in plain words.
# A fresh emulator holds a blank drawing: "Whole drawing" as Photoshop (PSD) is refused ("nothing is drawn yet"), and
# SVG is refused (no editable line). After each, Downloads must hold no .psd / .svg, and the banner's words are shot
# in a burst and read from the screen's text. Then "This board" as PSD is NOT refused and must write a real file (the
# control: the check can see a file when one is made).
. "$HERE_LIB/lib_app.sh"
adb shell pm enable com.android.documentsui >/dev/null 2>&1
adb logcat -c
adb shell am start -n "$PKG/cc.joycreator.joybrush.android.JoyBrushActivity" >/dev/null
settle 12
shot 00_canvas

listing() { dump "$1"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | head -${2:-50}; }
result() { echo "$1" | tee -a "$OUT/result.txt"; }
open_export() {
    tap_text "Joybot"; settle 3
    tap_text "Files:" || tap_text "Files"; settle 2
    tap_text "Export…"; settle 3
}
# Words on screen right after the save: a burst of shots and text dumps, so a banner that goes by is still caught.
burst() {
    for i in 1 2 3 4; do
        shot "$1_after_$i"
        dump "$1_after_$i"; python3 "$HERE_LIB/uia.py" list /tmp/ui.xml | grep -i -E "export|drawn|safe|line|couldn" >> "$OUT/$1_words.txt"
        settle 1
    done
    sort -u "$OUT/$1_words.txt" -o "$OUT/$1_words.txt" 2>/dev/null
    echo "--- words on screen after $1:"; cat "$OUT/$1_words.txt"
}
save_in_picker() {
    settle 5
    shot "$1_picker"
    listing "$1_picker" 30
    tap_text "=SAVE" || tap_text "=Save" || tap_text "SAVE"
    burst "$1"
}
# /sdcard is a link: Android's find does not follow it without the trailing slash (the first run saw no file at all).
files_now() { adb shell 'find /storage/emulated/0/ \( -name "*.psd" -o -name "*.svg" \) 2>/dev/null | while read -r f; do ls -l "$f"; done'; }

before=$(files_now); echo "$before" > "$OUT/files_before.txt"

# ---- 1. Whole drawing as PSD on a blank drawing: refused, no file left
open_export
shot 10_export_menu
listing 10_export_menu 60
tap_text "Whole drawing" || result "INFO no 'Whole drawing' text; the menu's rows: see 10_export_menu"
settle 2
shot 11_whole_chosen
tap_text "Export as Photoshop (PSD)"; save_in_picker 12_whole_psd
after1=$(files_now); echo "$after1" > "$OUT/files_after_whole_psd.txt"
if echo "$after1" | grep -q "\.psd"; then
    result "FAIL EXP whole-drawing PSD refusal left a file: $(echo "$after1" | grep '\.psd')"
else
    result "PASS EXP whole-drawing PSD on a blank drawing left no file"
fi

# ---- 2. SVG on a blank drawing: refused, no file left
open_export
tap_text "Export as SVG"; save_in_picker 13_svg
after2=$(files_now); echo "$after2" > "$OUT/files_after_svg.txt"
if echo "$after2" | grep -q "\.svg"; then result "FAIL EXP SVG refusal left a file: $(echo "$after2" | grep '\.svg')"
else result "PASS EXP SVG on a blank drawing left no file"; fi

# ---- 3. Control: This board as PSD writes a real file
open_export
tap_text "This board"; settle 2
tap_text "Export as Photoshop (PSD)"; save_in_picker 14_board_psd
after3=$(files_now); echo "$after3" > "$OUT/files_after_board_psd.txt"
if echo "$after3" | grep "\.psd" | grep -qv " 0 "; then result "PASS control: This board as PSD wrote a file the check can see"
else result "FAIL control: This board as PSD wrote nothing, so the checks above prove nothing"; fi

adb logcat -d | grep -i -E "JbPopups|JoyBrushSave|Couldn|nothing is drawn|editable line|PlainWords" | tail -60 > "$OUT/logcat_words.txt"
echo "--- log lines with the words"; cat "$OUT/logcat_words.txt"
cat "$OUT/result.txt"
