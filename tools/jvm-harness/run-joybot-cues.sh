#!/usr/bin/env bash
# JoybotCuesTest: every tool Joybot's agent can run has an animation (owner, 12-04), off device. Pure Java.
#
# Usage:  bash tools/jvm-harness/run-joybot-cues.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-joybot-cues
rm -rf "$OUT"; mkdir -p "$OUT"
L=app/src/main/java/com/fadcam/ui/lobby
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  $L/JoybotCues.java tools/jvm-harness/JoybotCuesTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.lobby.JoybotCuesTest || exit 1
