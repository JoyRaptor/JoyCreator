#!/usr/bin/env bash
# FineScrubTest: PLAY-g2, every frame of a film is in reach of a finger on the player's bar.
#   bash tools/jvm-harness/run-finescrub.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-finescrub
rm -rf "$OUT"; mkdir -p "$OUT"
P=app/src/main/java/com/fadcam/ui/player
javac -nowarn -encoding UTF-8 -d "$OUT" $P/FineScrub.java $P/PlayerRule.java tools/jvm-harness/FineScrubTest.java || exit 1
java -cp "$OUT" com.fadcam.ui.player.FineScrubTest
