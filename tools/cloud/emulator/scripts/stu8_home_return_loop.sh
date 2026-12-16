# STU-8e: AFTER HOME AND BACK A SPED-UP LOOP IS STILL IN THE SAME PASS, on the emulator (sourced by run.sh).
# The editor saves the gapless engine's position when it stops and seeks back to it when it starts. That position
# added a pass's TIMELINE start to the player's SOURCE position, so in pass n of a 2x loop it went back to an earlier
# pass at another place. Same project as stu8_export_return_loop (2x clip, 60 s NORMAL loop, paused after 40 s of
# play); Home instead of the export. Judges: the clock and the frame number after coming back are the paused ones.
ER_SPEED=2.0; ER_OUT=8000; ER_LOOP_AFTER=60000; ER_PLAY_S=40; ER_MODE=home
. "$HERE_LIB/scripts/stu8_export_return.sh"
