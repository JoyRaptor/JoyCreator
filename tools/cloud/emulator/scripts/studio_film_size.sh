# STU-g1: the film's size in pixels is written where its shape is chosen, at Crop and at Export.
# A 1440 x 1080 clip: Film shape says the film is 1440 x 1080; 16:9 makes it 1920 x 1080 (it was 1440 x 810, a size
# no one names); Crop says it cuts this clip only and names the film's size; "Make the film 4:3 too" changes the
# film; the export's sizes carry their pixels. Every project and file here is made up.
. "$HERE_LIB/lib_edge_studio.sh"
through_intro; settle 2
media; vid four 1440x1080 3
proj TEST-filmsize '{"clips":[c("four",3000)]}'
yes_no() { if [ "$2" = 1 ]; then say "PASS $1"; else say "FAIL $1"; fi; }
said() { has "$2" && yes_no "$1" 1 || yes_no "$1" 0; }   # <what> <words that must be on screen>
# a tool of the bottom strip, swiping the strip until it shows
strip_tool() {
    local i
    for i in 1 2 3 4 5 6 7 8 9; do
        tap_text "$1" >/dev/null 2>&1 && return 0
        adb shell input swipe 950 2112 250 2112 600; settle 1
    done
    return 1
}
X=$(printf '\303\227')   # the times sign the app writes

open_studio TEST-filmsize; for i in 1 2; do tap_text "Got it" >/dev/null 2>&1; settle 1; done
see editor
strip_tool tool_canvas || say "FAIL no Film shape tool in the strip"; settle 4
see shape_sheet
said "the sheet is called Film shape" "Film shape"
said "it says the film's size now" "The film is now 1440 $X 1080"
said "16:9 is written with the size it gives this film" "1920 $X 1080  Full HD"
said "9:16 is written with its size" "1080 $X 1920  Full HD"
said "square is written with its size" "1080 $X 1080"
said "it says the whole film changes" "Changes the whole film"
tap_text "16:9" >/dev/null 2>&1; settle 1; shot shape_toast; settle 3
calm "film shape: 16:9"
strip_tool tool_canvas; settle 4
see shape_sheet_16_9
said "after 16:9 the film is 1920 x 1080" "The film is now 1920 $X 1080  Full HD"
key 4; settle 2

strip_tool tool_crop || say "FAIL no Crop tool in the strip"; settle 5
see crop_bar
said "Crop says it cuts this clip only, and the film's size" "Cuts this clip only. The film stays 1920 $X 1080 (16:9)."
said "Crop says the size of the part kept" "Kept part 1440 $X 1080"
has "Make the film" && yes_no "no offer to change the film before a shape is picked" 0 || yes_no "no offer to change the film before a shape is picked" 1
tap_text "=4:3" >/dev/null 2>&1; settle 3
see crop_4_3
said "with 4:3 picked, the film can follow in one tap" "Make the film 4:3 too"
tap_text "Make the film 4:3 too" >/dev/null 2>&1; settle 1; shot crop_film_too_toast; settle 3
see crop_film_too
said "the film followed: 1440 x 1080" "The film stays 1440 $X 1080 (4:3)."
has "Make the film" && yes_no "the offer goes once the film has that shape" 0 || yes_no "the offer goes once the film has that shape" 1
calm "crop: film too"
tap_text crop_btn_cancel >/dev/null 2>&1; settle 4

tap_text btn_export >/dev/null 2>&1; settle 4
see export_sheet
said "the export's size row carries the film's pixels" "As the film"
said "the export's size is the film's" "1440 $X 1080"
said "it says an export is never bigger than the film" "Never made bigger than the film."
calm "export sheet"
grep -q "^F" "$RES" && echo "SOME FAILED" || echo "ALL PASS"
