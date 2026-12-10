#!/usr/bin/env bash
# DOOR-2 DR2-c (12-09): the lobby's Recent work row gives the newest of each kind a slot (default) or shows the
# newest ten as before (Settings). Plain javac, no Gradle, no Android. See RecentSlotsTest.java.
# Usage:  bash tools/jvm-harness/run-recentslots.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-recentslots.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT"   app/src/main/java/com/fadcam/ui/lobby/RecentSlots.java   tools/jvm-harness/RecentSlotsTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/lobby/RecentSlotsTest.class" ] || { echo "the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.lobby.RecentSlotsTest
