#!/usr/bin/env bash
# JoybotIdlesTest: Joybot's idle acts schedule (job 22: weights, cooldowns, triggers), off device. Pure Java.
#
# Usage:  bash tools/jvm-harness/run-joybot-idles.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-joybot-idles
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" -sourcepath "tools/jvm-harness/stubs" \
  app/src/main/java/com/fadcam/ui/lobby/JoybotIdles.java tools/jvm-harness/JoybotIdlesTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.lobby.JoybotIdlesTest || exit 1
