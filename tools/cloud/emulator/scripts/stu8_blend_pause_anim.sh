#!/usr/bin/env bash
# STU-8d: the pause-inside-a-blend check (stu8_blend_pause.sh) with the phone's ANIMATIONS ON.
#
# The emulator runs with animations off (run.sh), and an app from before the fix then never shows a shader blend at
# all: its wall-clock animation is over at the first frame. With animations on, that app shows the owner's bug
# itself ("pause does not pause"): paused inside the blend, the picture runs on to the next clip and the clock hops
# there. The fixed app passes both ways, because its blend asks the film's clock and no animation.
adb shell settings put global animator_duration_scale 1
trap 'adb shell settings put global animator_duration_scale 0' EXIT
echo "animations on: animator_duration_scale=$(adb shell settings get global animator_duration_scale | tr -d '\r')"
. "$HERE_LIB/scripts/stu8_blend_pause.sh"
