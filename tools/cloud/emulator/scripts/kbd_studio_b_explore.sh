# Look at the seeded projects and the doors of each Studio panel (pictures and control lists).
. "$HERE_LIB/scripts/kbd_studio_b_lib.sh"
seed_projects
open_project kbd-b-main
see main
tap_text "tool_transcript"; settle 4; see transcript
open_project kbd-b-main
tap_text "tool_move"; settle 4; see move
open_project kbd-b-main
tap_text "tool_sprites"; settle 4; see sprites
open_project kbd-b-main
hold 540 560; settle 4; see pic_hold
open_project kbd-b-main
tap_text "btn_asset_browser"; settle 5; see assets
open_project kbd-b-slide
see slide
open_project kbd-b-text-mid
see text_mid
open_project kbd-b-text-low
see text_low
finish_script
