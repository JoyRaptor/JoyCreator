# STU-8e: AFTER AN EXPORT A SPED-UP LOOP GOES BACK TO THE SAME PASS, on the emulator (sourced by run.sh).
# The engine's position inside a clip added a pass's TIMELINE start to the player's SOURCE position, and that position
# is what an export saves and seeks back to. A 2x clip (8 s of film in 4 s) with a NORMAL loop of 8 s after it: three
# passes of 4 s, one player (a lone looped clip plays on the gapless engine). Paused in its third pass (about 9 s), the
# old sum (8000 + local) went back 4 s early, into the second pass, which shows the SAME picture (every pass replays
# the film from its start) but the clock reads 4 s less. So the clock is the judge: stu8_export_return's
# "the clock reads the same before and after the export".
# The emulator plays at about a quarter of real time (run 49787401437 paused at 00:02 after 9 s, still in the first
# pass), so it plays 40 s to get past the first pass's 4 s.
ER_SPEED=2.0; ER_OUT=8000; ER_LOOP_AFTER=8000; ER_PLAY_S=40
. "$HERE_LIB/scripts/stu8_export_return.sh"
