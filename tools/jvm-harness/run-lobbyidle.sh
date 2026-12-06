#!/usr/bin/env bash
# HERO-1 follow-up (12-05): the lobby draws only when something visibly moves; Joybot's idle hover steps.
# Plain javac, no Gradle, no Android. See LobbyIdleTest.java.
# Usage:  bash tools/jvm-harness/run-lobbyidle.sh
set -u
cd "$(dirname "$0")/../.." || exit 1
OUT=tools/jvm-harness/out-lobbyidle.$$
trap 'rm -rf "$OUT"' EXIT
rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT"   app/src/main/java/com/fadcam/ui/lobby/JoybotHover.java   tools/jvm-harness/LobbyIdleTest.java || exit 1
[ -f "$OUT/com/fadcam/ui/lobby/LobbyIdleTest.class" ] || { echo "the compile did not run"; exit 1; }
java -cp "$OUT" com.fadcam.ui.lobby.LobbyIdleTest
