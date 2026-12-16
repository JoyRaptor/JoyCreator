# STU-8e: AFTER AN EXPORT A SPED-UP LOOP GOES BACK TO THE SAME PASS, on the emulator (sourced by run.sh).
# The engine's position inside a clip added a pass's TIMELINE start to the player's SOURCE position, and that position
# is what an export saves and seeks back to. A 2x clip (8 s of film in 4 s) with a NORMAL loop after it (passes of 4 s), one player (a lone looped clip plays on the gapless engine).
# Paused in pass n, the old sum saved (n x 4000) + local and went back into an EARLIER pass at a different place: run
# 49787401437 (joy-creator) paused in the second pass on frame 34 (1133 ms in) and came back on frame 154 (4000 + 1133
# read as source). So the judges are stu8_export_return's frame checks: the picture after the export is the paused one.
# The emulator's speed varies (run 49787401437 paused at 00:02 after 9 s, runs 49789629694/49789800892 reached the end
# of 12 s within 40 s), so the loop is 60 s long (fifteen passes of 4 s) and 40 s of play lands in a later pass at
# anything from a quarter of real time to full speed.
# 42 s, not 40: a whole number of 4 s passes paused 50 ms into a pass, on frame 3 (run 49819138159), too near the
# pass start for the frame checks; 42 s pauses about half-way through one.
ER_SPEED=2.0; ER_OUT=8000; ER_LOOP_AFTER=60000; ER_PLAY_S=42
. "$HERE_LIB/scripts/stu8_export_return.sh"
