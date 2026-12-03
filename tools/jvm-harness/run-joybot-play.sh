#!/usr/bin/env bash
# JoybotPlayTest: Joybot tumbles, shouts, lifts, scoots, takes notes and hops on options (job 21), off device. Pure Java.
#
# Usage:  bash tools/jvm-harness/run-joybot-play.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-joybot-play
rm -rf "$OUT"; mkdir -p "$OUT"
L=app/src/main/java/com/fadcam/ui/lobby
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  $L/JoybotNotes.java $L/JoybotShouts.java $L/JoybotTumble.java $L/JoybotGesture.java $L/JoybotAway.java \
  $L/JoybotLift.java $L/JoybotHops.java tools/jvm-harness/JoybotPlayTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.lobby.JoybotPlayTest || exit 1
