#!/usr/bin/env bash
# JoybotShowOffTest: Joybot's swoop to his corner, show-off moves, three quick taps and milestones (BOT5-d), off device.
# Pure Java: only the annotation stubs.
#
# Usage:  bash tools/jvm-harness/run-joybot-showoff.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-joybot-showoff
rm -rf "$OUT"; mkdir -p "$OUT"
L=app/src/main/java/com/fadcam/ui/lobby
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  $L/arrival/CornerSwoop.java $L/JoybotStunts.java $L/JoybotTriple.java $L/JoybotMilestones.java \
  tools/jvm-harness/JoybotShowOffTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/lobby/JoybotShowOffTest.class" ] || { echo "no JoybotShowOffTest class: compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.lobby.JoybotShowOffTest || exit 1
