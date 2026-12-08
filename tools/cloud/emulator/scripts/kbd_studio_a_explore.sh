# Learn the screens: the seeded project upright and sideways, with each door opened once.
. "$HERE_LIB/scripts/kbd_studio_a_lib.sh"
seed
fresh 0
look main_up
# the tool row, scrolled
swipe 950 2130 100 2130 400; settle 2; look tools_up_2
swipe 950 2130 100 2130 400; settle 2; look tools_up_3
fresh 0
go "Keyboard check" 3; look rename; typing row01
fresh 0
go "tool_captions" 3; look captions
go "Fit" 2; look captions_fit
fresh 0
go "tool_transcript" 4; look transcript
fresh 0
go "tool_export" 3; has "File name" || { go "Export" 3; }; look export
fresh 0
go "tool_adjustment" 3; look fx
fresh 1
look main_side
swipe 2100 1030 300 1030 400; settle 2; look tools_side_2
cat "$OUT/real.txt"
