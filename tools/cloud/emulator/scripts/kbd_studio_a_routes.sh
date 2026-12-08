# The way to each text box (sourced).
swipe_up_sheet() { if [ "$ROT" = 1 ]; then swipe 1100 850 1100 300 500; else swipe 540 1850 540 1000 500; fi; settle 2; }
r01() { go "=Keyboard check" 3; }
r17() { go "time_current" 3; }
r21() { tool tool_canvas && { has "Custom" || swipe_up_sheet; } && go "Custom" 3; }
r22() { tool tool_filter && { has "Save as preset" || swipe_up_sheet; } && go "Save as preset" 3; }
r23() { tool tool_adjustment && { has "Save look" || swipe_up_sheet; } && go "Save look" 3; }
r02() { tool tool_crop && { has "Custom" || { if [ "$ROT" = 1 ]; then swipe 1600 250 500 250 400; else swipe 900 1500 200 1500 400; fi; settle 1; }; } && go "Custom" 3; }
